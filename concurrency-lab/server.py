#!/usr/bin/env python3
"""Lightweight seat-contention lab for the cinema graduation project.

This process serves the standalone demo page and forwards requests to the
existing Spring Boot application. It intentionally uses only Python's standard
library so the lab has no build step and no extra runtime dependency.
"""

from __future__ import annotations

import argparse
import json
import os
import secrets
import statistics
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import date, datetime, timedelta
from functools import partial
from http.cookiejar import CookieJar
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any


ROOT = Path(__file__).resolve().parent
DEFAULT_BACKEND = os.environ.get("CINEMA_LAB_BACKEND", "http://127.0.0.1:8080")
DEFAULT_PORT = int(os.environ.get("CINEMA_LAB_PORT", "8099"))
MAX_REQUESTS = 200


class LabError(Exception):
    def __init__(self, message: str, status: int = 400):
        super().__init__(message)
        self.status = status


class BackendClient:
    """Small Session-aware JSON client for one Spring Boot origin."""

    def __init__(
        self,
        base_url: str,
        cookie_header: str | None = None,
        timeout: float = 30.0,
    ):
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self.cookie_header = cookie_header
        self.cookie_jar = CookieJar() if cookie_header is None else None
        handlers: list[urllib.request.BaseHandler] = [urllib.request.ProxyHandler({})]
        if self.cookie_jar is not None:
            handlers.append(urllib.request.HTTPCookieProcessor(self.cookie_jar))
        self.opener = urllib.request.build_opener(*handlers)

    def call(self, method: str, path: str, body: Any = None) -> dict[str, Any]:
        data = None
        headers = {
            "Accept": "application/json",
            "Content-Type": "application/json",
            "Connection": "close",
        }
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        if self.cookie_header:
            headers["Cookie"] = self.cookie_header
        request = urllib.request.Request(
            self.base_url + path,
            data=data,
            headers=headers,
            method=method,
        )
        try:
            with self.opener.open(request, timeout=self.timeout) as response:
                return self._decode(response.read())
        except urllib.error.HTTPError as exc:
            return self._decode(exc.read(), fallback_code=exc.code)
        except (urllib.error.URLError, TimeoutError) as exc:
            reason = getattr(exc, "reason", exc)
            return {"code": -1, "msg": f"后端请求失败: {reason}"}

    def session_cookie(self) -> str:
        if self.cookie_header:
            return self.cookie_header
        if self.cookie_jar is None:
            return ""
        return "; ".join(
            f"{cookie.name}={cookie.value}" for cookie in self.cookie_jar
        )

    @staticmethod
    def _decode(raw: bytes, fallback_code: int = -1) -> dict[str, Any]:
        text = raw.decode("utf-8", errors="replace")
        try:
            parsed = json.loads(text)
            if isinstance(parsed, dict):
                return parsed
            return {"code": fallback_code, "msg": "后端返回了非对象 JSON", "data": parsed}
        except json.JSONDecodeError:
            return {"code": fallback_code, "msg": text[:500] or "后端返回空响应"}


class LabState:
    def __init__(self, default_backend: str):
        self.lock = threading.RLock()
        self.run_lock = threading.Lock()
        self.default_backend = default_backend
        self.backend_url = default_backend
        self.client: BackendClient | None = None
        self.user: dict[str, Any] | None = None
        self.sessions: list[dict[str, Any]] = []
        self.last_run: dict[str, Any] | None = None
        self.history: list[dict[str, Any]] = []

    def snapshot(self) -> dict[str, Any]:
        with self.lock:
            return {
                "authenticated": self.client is not None,
                "backendUrl": self.backend_url,
                "user": self.user,
                "run": self.last_run,
                "history": list(self.history),
            }


STATE: LabState | None = None


def _require_auth() -> dict[str, Any]:
    assert STATE is not None
    with STATE.lock:
        if STATE.client is None or STATE.user is None:
            raise LabError("请先连接并登录影院系统", 401)
        return {
            "client": STATE.client,
            "user": STATE.user,
            "backend_url": STATE.backend_url,
        }


def _expect_ok(response: dict[str, Any], action: str) -> Any:
    if response.get("code") != 0:
        raise LabError(f"{action}失败: {response.get('msg', '未知错误')}", 502)
    return response.get("data")


def _normalise_backend_url(raw: str) -> str:
    value = (raw or "").strip().rstrip("/")
    parsed = urllib.parse.urlsplit(value)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        raise LabError("后端地址必须是完整的 http:// 或 https:// 地址")
    if parsed.query or parsed.fragment:
        raise LabError("后端地址不能包含查询参数或片段")
    return value


def _login(payload: dict[str, Any]) -> dict[str, Any]:
    assert STATE is not None
    backend_url = _normalise_backend_url(payload.get("backendUrl", DEFAULT_BACKEND))
    username = str(payload.get("username", "")).strip()
    password = str(payload.get("password", ""))
    if not username or not password:
        raise LabError("请输入用户名和密码")

    client = BackendClient(backend_url)
    login_response = client.call(
        "POST",
        "/api/auth/login",
        {"username": username, "password": password},
    )
    _expect_ok(login_response, "登录")
    me = _expect_ok(client.call("GET", "/api/auth/me"), "读取登录身份")
    sessions = _load_sessions(client)

    with STATE.lock:
        STATE.backend_url = backend_url
        STATE.client = client
        STATE.user = me
        STATE.sessions = sessions
        STATE.last_run = None
        STATE.history = []
    return {
        "authenticated": True,
        "backendUrl": backend_url,
        "user": me,
        "sessionCount": len(sessions),
    }


def _load_sessions(client: BackendClient) -> list[dict[str, Any]]:
    cinemas = _expect_ok(client.call("GET", "/cinema/list"), "读取影院")
    rows: list[dict[str, Any]] = []
    movie_cache: dict[int, dict[str, Any]] = {}
    today = date.today()

    for cinema in cinemas or []:
        cinema_id = int(cinema["id"])
        halls = _expect_ok(
            client.call("GET", f"/cinema/{cinema_id}/halls"),
            "读取影厅",
        ) or []
        hall_names = {int(item["id"]): item.get("name", "") for item in halls}
        for offset in range(8):
            day = (today + timedelta(days=offset)).isoformat()
            path = (
                f"/session/list?cinemaId={cinema_id}&date={day}&availableOnly=true"
            )
            sessions = client.call("GET", path)
            if sessions.get("code") != 0:
                continue
            for session in sessions.get("data") or []:
                movie_id = int(session["movieId"])
                if movie_id not in movie_cache:
                    movie_response = client.call("GET", f"/movie/{movie_id}")
                    movie_cache[movie_id] = (
                        movie_response.get("data") or {}
                        if movie_response.get("code") == 0
                        else {}
                    )
                movie = movie_cache[movie_id]
                rows.append(
                    {
                        "id": int(session["id"]),
                        "cinemaId": cinema_id,
                        "cinemaName": cinema.get("name", f"影院 {cinema_id}"),
                        "hallId": int(session["hallId"]),
                        "hallName": hall_names.get(
                            int(session["hallId"]), f"影厅 {session['hallId']}"
                        ),
                        "movieId": movie_id,
                        "movieName": movie.get("name") or f"影片 {movie_id}",
                        "startTime": session.get("startTime"),
                        "endTime": session.get("endTime"),
                        "basePrice": session.get("basePrice"),
                    }
                )
    rows.sort(key=lambda item: item.get("startTime") or "")
    return rows[:80]


def _seat_map(session_id: int) -> dict[str, Any]:
    auth = _require_auth()
    client: BackendClient = auth["client"]
    response = client.call("GET", f"/session/{session_id}/seatmap?need=1")
    raw = _expect_ok(response, "读取座位图")
    rows = []
    for row in raw.get("rows") or []:
        rows.append(
            {
                "rowNo": int(row["rowNo"]),
                "seats": [
                    {
                        "seatId": int(seat["seatId"]),
                        "colNo": int(seat["colNo"]),
                        "status": int(seat["status"]),
                        "area": seat.get("area"),
                        "price": seat.get("price"),
                    }
                    for seat in row.get("seats") or []
                ],
            }
        )
    return {
        "sessionId": int(raw["sessionId"]),
        "hallId": int(raw["hallId"]),
        "rowCount": int(raw["rowCount"]),
        "colCount": int(raw["colCount"]),
        "rows": rows,
        "recommend": raw.get("recommend") or [],
        "recommendRows": raw.get("recommendRows") or [],
    }


def _find_seat(seat_map: dict[str, Any], seat_id: int) -> dict[str, Any] | None:
    for row in seat_map.get("rows") or []:
        for seat in row.get("seats") or []:
            if int(seat["seatId"]) == seat_id:
                return {**seat, "rowNo": int(row["rowNo"])}
    return None


def _previous_unpaid_order(
    client: BackendClient, session_id: int
) -> dict[str, Any] | None:
    response = client.call("GET", "/order/list")
    if response.get("code") != 0:
        return None
    for order in response.get("data") or []:
        if (
            int(order.get("sessionId", -1)) == session_id
            and int(order.get("status", -1)) == 10
        ):
            return order
    return None


def _release_winner(client: BackendClient, run: dict[str, Any]) -> bool:
    winner = run.get("winner")
    if not winner or run.get("winnerReleased"):
        return bool(run.get("winnerReleased"))
    response = client.call("POST", f"/order/{int(winner['id'])}/cancel")
    if response.get("code") == 0:
        run["winnerReleased"] = True
        run["winnerStatus"] = "已取消"
        return True
    run["releaseError"] = response.get("msg", "释放失败")
    return False


def _begin_run(payload: dict[str, Any]) -> dict[str, Any]:
    assert STATE is not None
    auth = _require_auth()
    client: BackendClient = auth["client"]
    try:
        session_id = int(payload.get("sessionId"))
        seat_id = int(payload.get("seatId"))
        total = int(payload.get("threads", 50))
    except (TypeError, ValueError) as exc:
        raise LabError("场次、座位和并发数必须是整数") from exc
    if total < 2 or total > MAX_REQUESTS:
        raise LabError(f"并发数必须在 2 到 {MAX_REQUESTS} 之间")
    if not STATE.run_lock.acquire(blocking=False):
        raise LabError("已有实验正在运行，请等待本轮结束", 409)

    try:
        seat_map = _seat_map(session_id)
        target = _find_seat(seat_map, seat_id)
        if target is None:
            raise LabError("目标座位不属于该场次")
        if int(target["status"]) != 0:
            raise LabError("目标座位当前不可售，请重新选择")

        run_id = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + secrets.token_hex(2)
        run = {
            "runId": run_id,
            "status": "running",
            "phase": "准备并发请求",
            "startedAt": datetime.now().isoformat(timespec="seconds"),
            "total": total,
            "completed": 0,
            "successCount": 0,
            "failureCount": 0,
            "target": {
                "sessionId": session_id,
                "seatId": seat_id,
                "seatLabel": f"{target['rowNo']}排{target['colNo']}座",
                "rowNo": target["rowNo"],
                "colNo": target["colNo"],
                "price": target.get("price"),
            },
            "results": [
                {
                    "index": index,
                    "state": "queued",
                    "requestId": f"lab-{run_id}-{index + 1:03d}",
                    "code": None,
                    "latencyMs": None,
                    "msg": "等待发令",
                }
                for index in range(total)
            ],
            "winner": None,
            "winnerReleased": False,
            "dbProof": None,
            "pass": None,
            "failureReasons": [],
            "latency": None,
            "wallTimeMs": None,
            "autoReleasePrevious": bool(payload.get("autoReleasePrevious", True)),
        }
        with STATE.lock:
            STATE.last_run = run
    except Exception:
        STATE.run_lock.release()
        raise

    worker = threading.Thread(
        target=_execute_run,
        args=(client, run, auth["user"]),
        name=f"seat-rush-{run_id}",
        daemon=True,
    )
    worker.start()
    return {"accepted": True, "runId": run_id}


def _execute_run(
    client: BackendClient,
    run: dict[str, Any],
    user: dict[str, Any],
) -> None:
    assert STATE is not None
    try:
        if STATE.last_run is not run:
            return
        previous_was_released = False
        if run.get("autoReleasePrevious"):
            with STATE.lock:
                previous = None
                for item in STATE.history:
                    if item.get("winner") and not item.get("winnerReleased"):
                        previous = item
                if previous is None and len(STATE.history) == 0:
                    previous = None
            # The full previous run is kept in the last slot before replacement.
            # A winner left behind by the immediately preceding run is released
            # here through the order-history check below.
            del previous_was_released
            pending = _previous_unpaid_order(client, int(run["target"]["sessionId"]))
            if pending is not None:
                run["phase"] = "释放上一轮待支付订单"
                cancel = client.call("POST", f"/order/{int(pending['id'])}/cancel")
                if cancel.get("code") != 0:
                    raise LabError(
                        f"上一轮订单释放失败: {cancel.get('msg', '未知错误')}"
                    )
                time.sleep(0.08)

        run["phase"] = "检查座位状态"
        before = _seat_map(int(run["target"]["sessionId"]))
        target = _find_seat(before, int(run["target"]["seatId"]))
        if target is None or int(target["status"]) != 0:
            raise LabError("发令前座位已不可售，请重新选择座位")

        cookie = client.session_cookie()
        if not cookie:
            raise LabError("登录 Session Cookie 丢失，请重新登录")

        total = int(run["total"])
        barrier = threading.Barrier(total + 1)
        workers: list[threading.Thread] = []
        started_wall = time.perf_counter()

        def send(index: int) -> None:
            request_id = run["results"][index]["requestId"]
            worker_client = BackendClient(client.base_url, cookie_header=cookie)
            try:
                barrier.wait(timeout=15)
                start = time.perf_counter()
                response = worker_client.call(
                    "POST",
                    "/order/lock",
                    {
                        "sessionId": int(run["target"]["sessionId"]),
                        "seatIds": [int(run["target"]["seatId"])],
                        "requestId": request_id,
                    },
                )
                latency_ms = round((time.perf_counter() - start) * 1000, 1)
                code = response.get("code")
                order = response.get("data") if code == 0 else None
                result = {
                    "index": index,
                    "state": "success" if code == 0 else "rejected",
                    "requestId": request_id,
                    "code": code,
                    "latencyMs": latency_ms,
                    "msg": response.get("msg") or ("订单已创建" if code == 0 else "请求被拒绝"),
                    "orderId": order.get("id") if isinstance(order, dict) else None,
                    "orderNo": order.get("orderNo") if isinstance(order, dict) else None,
                }
            except threading.BrokenBarrierError:
                result = {
                    "index": index,
                    "state": "error",
                    "requestId": request_id,
                    "code": -2,
                    "latencyMs": None,
                    "msg": "并发发令失败",
                }
            except Exception as exc:  # Keep one bad client from aborting the lab.
                result = {
                    "index": index,
                    "state": "error",
                    "requestId": request_id,
                    "code": -3,
                    "latencyMs": None,
                    "msg": f"客户端异常: {exc}",
                }

            with STATE.lock:
                run["results"][index] = result
                run["completed"] += 1
                if result["code"] == 0:
                    run["successCount"] += 1
                else:
                    run["failureCount"] += 1
                    if len(run["failureReasons"]) < 12:
                        run["failureReasons"].append(result["msg"])

        for index in range(total):
            thread = threading.Thread(target=send, args=(index,), daemon=True)
            workers.append(thread)
            thread.start()

        run["phase"] = "同步发令"
        barrier.wait(timeout=20)
        for thread in workers:
            thread.join(timeout=45)

        wall_ms = round((time.perf_counter() - started_wall) * 1000, 1)
        results = [item for item in run["results"] if item.get("state") != "queued"]
        latencies = [
            float(item["latencyMs"])
            for item in results
            if item.get("latencyMs") is not None
        ]
        winners = [item for item in results if item.get("code") == 0]
        winner = winners[0] if winners else None
        failure_reasons: dict[str, int] = {}
        for item in results:
            if item.get("code") != 0:
                reason = item.get("msg") or "未知拒绝"
                failure_reasons[reason] = failure_reasons.get(reason, 0) + 1

        run["phase"] = "回读数据库订单"
        db_proof: dict[str, Any] | None = None
        if winner and winner.get("orderId") is not None:
            detail_response = client.call("GET", f"/order/{int(winner['orderId'])}")
            detail = detail_response.get("data") or {}
            after = _seat_map(int(run["target"]["sessionId"]))
            after_seat = _find_seat(after, int(run["target"]["seatId"]))
            order_list = client.call("GET", "/order/list")
            persisted_matches = 0
            if order_list.get("code") == 0:
                winner_ids = {
                    int(item["orderId"])
                    for item in winners
                    if item.get("orderId") is not None
                }
                persisted_matches = sum(
                    1
                    for order in order_list.get("data") or []
                    if int(order.get("id", -1)) in winner_ids
                )
            db_proof = {
                "readBackOk": detail_response.get("code") == 0,
                "orderId": detail.get("id"),
                "orderNo": detail.get("orderNo"),
                "requestId": winner.get("requestId"),
                "status": detail.get("status"),
                "statusDesc": detail.get("statusDesc") or "待支付",
                "createdAt": detail.get("createdAt"),
                "seatLabels": detail.get("seatLabels"),
                "seatStatus": after_seat.get("status") if after_seat else None,
                "seatStatusDesc": (
                    "已锁"
                    if after_seat and int(after_seat["status"]) == 1
                    else "未锁定"
                ),
                "persistedMatches": persisted_matches,
                "memberId": detail.get("memberId"),
            }

        run["winner"] = winner
        run["dbProof"] = db_proof
        run["failureReasons"] = [
            {"reason": reason, "count": count}
            for reason, count in sorted(
                failure_reasons.items(), key=lambda item: item[1], reverse=True
            )
        ]
        run["latency"] = _latency_summary(latencies)
        run["wallTimeMs"] = wall_ms
        run["pass"] = bool(
            len(winners) == 1
            and db_proof
            and db_proof.get("readBackOk")
            and db_proof.get("persistedMatches") == 1
            and db_proof.get("seatStatus") == 1
        )
        run["status"] = "passed" if run["pass"] else "failed"
        run["phase"] = "实验通过" if run["pass"] else "结果异常"
        run["finishedAt"] = datetime.now().isoformat(timespec="seconds")
        run["operator"] = user.get("username")
        run["resultSummary"] = {
            "winnerCount": len(winners),
            "databaseRecords": db_proof.get("persistedMatches") if db_proof else 0,
            "seatLocked": bool(db_proof and db_proof.get("seatStatus") == 1),
        }
        _append_history(run)
    except Exception as exc:
        run["status"] = "failed"
        run["phase"] = "实验中止"
        run["finishedAt"] = datetime.now().isoformat(timespec="seconds")
        run["error"] = str(exc)
        run["pass"] = False
        _append_history(run)
    finally:
        STATE.run_lock.release()


def _latency_summary(values: list[float]) -> dict[str, float] | None:
    if not values:
        return None
    ordered = sorted(values)
    index = max(0, min(len(ordered) - 1, int(len(ordered) * 0.95) - 1))
    return {
        "minMs": round(min(values), 1),
        "p50Ms": round(statistics.median(values), 1),
        "p95Ms": round(ordered[index], 1),
        "maxMs": round(max(values), 1),
        "avgMs": round(statistics.fmean(values), 1),
    }


def _append_history(run: dict[str, Any]) -> None:
    assert STATE is not None
    item = {
        "runId": run.get("runId"),
        "status": run.get("status"),
        "pass": run.get("pass"),
        "total": run.get("total"),
        "successCount": run.get("successCount"),
        "failureCount": run.get("failureCount"),
        "wallTimeMs": run.get("wallTimeMs"),
        "target": run.get("target"),
        "winner": run.get("winner"),
        "winnerReleased": run.get("winnerReleased"),
        "finishedAt": run.get("finishedAt"),
    }
    with STATE.lock:
        STATE.history.insert(0, item)
        STATE.history = STATE.history[:8]


def _release_last() -> dict[str, Any]:
    assert STATE is not None
    auth = _require_auth()
    client: BackendClient = auth["client"]
    with STATE.lock:
        run = STATE.last_run
        if not run or not run.get("winner"):
            raise LabError("当前没有可释放的实验订单")
        if run.get("winnerReleased"):
            return {
                "released": True,
                "alreadyReleased": True,
                "winnerReleased": True,
            }
        released = _release_winner(client, run)
        if not released:
            raise LabError(run.get("releaseError") or "释放失败", 502)
        return {"released": True, "winnerReleased": True}


class LabHandler(SimpleHTTPRequestHandler):
    server_version = "CinemaSeatRushLab/1.0"

    def end_headers(self) -> None:
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        super().end_headers()

    def do_GET(self) -> None:
        path = urllib.parse.urlsplit(self.path).path
        try:
            if path == "/lab/config":
                assert STATE is not None
                self._json(
                    200,
                    {
                        "backendUrl": STATE.default_backend,
                        "maxRequests": MAX_REQUESTS,
                        "defaultThreads": 50,
                    },
                )
                return
            if path == "/lab/status":
                assert STATE is not None
                self._json(200, STATE.snapshot())
                return
            if path == "/lab/sessions":
                _require_auth()
                with STATE.lock:
                    sessions = list(STATE.sessions)
                self._json(200, {"sessions": sessions})
                return
            if path == "/lab/seatmap":
                query = urllib.parse.parse_qs(urllib.parse.urlsplit(self.path).query)
                session_id = int((query.get("sessionId") or ["0"])[0])
                if session_id <= 0:
                    raise LabError("缺少有效场次 ID")
                self._json(200, {"seatMap": _seat_map(session_id)})
                return
            if path == "/health":
                self._json(200, {"ok": True})
                return
        except LabError as exc:
            self._json(exc.status, {"error": str(exc)})
            return
        except Exception as exc:
            self._json(500, {"error": f"实验工具异常: {exc}"})
            return
        super().do_GET()

    def do_POST(self) -> None:
        path = urllib.parse.urlsplit(self.path).path
        try:
            payload = self._read_json()
            if path == "/lab/login":
                self._json(200, _login(payload))
                return
            if path == "/lab/run":
                self._json(202, _begin_run(payload))
                return
            if path == "/lab/release":
                self._json(200, _release_last())
                return
            if path == "/lab/logout":
                assert STATE is not None
                with STATE.lock:
                    STATE.client = None
                    STATE.user = None
                    STATE.sessions = []
                    STATE.last_run = None
                    STATE.history = []
                self._json(200, {"ok": True})
                return
            self._json(404, {"error": "接口不存在"})
        except LabError as exc:
            self._json(exc.status, {"error": str(exc)})
        except Exception as exc:
            self._json(500, {"error": f"实验工具异常: {exc}"})

    def _read_json(self) -> dict[str, Any]:
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b"{}"
        try:
            parsed = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise LabError("请求体不是合法 JSON") from exc
        if not isinstance(parsed, dict):
            raise LabError("请求体必须是 JSON 对象")
        return parsed

    def _json(self, status: int, payload: Any) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt: str, *args: Any) -> None:
        if args and str(args[0]).startswith(("GET /lab", "POST /lab")):
            return
        super().log_message(fmt, *args)


def main() -> None:
    global STATE
    parser = argparse.ArgumentParser(description="Cinema seat-contention demo lab")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument("--backend", default=DEFAULT_BACKEND)
    args = parser.parse_args()

    STATE = LabState(_normalise_backend_url(args.backend))
    handler = partial(LabHandler, directory=str(ROOT))
    server = ThreadingHTTPServer((args.host, args.port), handler)
    print(f"Seat Rush Lab: http://{args.host}:{args.port}")
    print(f"Backend: {STATE.default_backend}")
    print("Press Ctrl+C to stop.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopping lab.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
