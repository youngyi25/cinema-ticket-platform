#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
并发抢座验证：N 个已登录请求同时抢同一个座位，必须只有 1 个成功。

用法：
    CINEMA_ADMIN_USERNAME / CINEMA_ADMIN_PASSWORD 由环境变量提供
    python scripts/concurrency_test.py [threads] [base_url] [session_id]

脚本会通过管理员 Session 创建一个临时普通用户，再以该用户的 Cookie
并发提交不同 requestId 的真实锁座请求，验证 Redis Lua 的原子性。
"""
import datetime
import sys
import threading
import uuid

from e2e_common import ApiClient, create_ephemeral_user, login_from_env, resolve_credentials

THREADS = int(sys.argv[1]) if len(sys.argv) > 1 else 20
BASE = sys.argv[2] if len(sys.argv) > 2 else "http://127.0.0.1:8080"
REQUESTED_SESSION_ID = int(sys.argv[3]) if len(sys.argv) > 3 else None
lock = threading.Lock()
results = []


def list_upcoming_sessions(client, cinema_id, days=14):
    sessions = []
    today = datetime.date.today()
    for offset in range(days + 1):
        date = today + datetime.timedelta(days=offset)
        response = client.call(
            "GET", "/session/list?cinemaId=%d&date=%s&availableOnly=true"
            % (cinema_id, date.isoformat()))
        if response.get("code") == 0:
            sessions.extend(response.get("data") or [])
    return sorted(sessions, key=lambda item: item["startTime"])


def free_seat(client, session_id):
    response = client.call("GET", "/session/%d/seatmap?need=1" % session_id)
    if response.get("code") != 0:
        raise RuntimeError(response.get("msg", "读取座位图失败"))
    for row in response["data"]["rows"]:
        for seat in row["seats"]:
            if seat["status"] == 0:
                return seat["seatId"]
    raise RuntimeError("该场次已无空闲座位")


def main():
    resolve_credentials("CINEMA_ADMIN")
    admin = ApiClient(BASE)
    try:
        admin_me = login_from_env(admin, "CINEMA_ADMIN")
        if admin_me.get("data", {}).get("role") != "ADMIN":
            raise RuntimeError("CINEMA_ADMIN 账号不是管理员")
        user = create_ephemeral_user(admin, BASE, "并发验证用户")
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(2)

    if REQUESTED_SESSION_ID is not None:
        session_id = REQUESTED_SESSION_ID
    else:
        cinema_response = user.call("GET", "/cinema/list")
        if cinema_response.get("code") != 0 or not cinema_response.get("data"):
            print("影院列表不可用", file=sys.stderr)
            sys.exit(2)
        cinema_id = cinema_response["data"][0]["id"]
        sessions = list_upcoming_sessions(user, cinema_id)
        if not sessions:
            print("没有可售场次，请先创建排片。", file=sys.stderr)
            sys.exit(2)
        session_id = sessions[0]["id"]

    seat_id = free_seat(user, session_id)
    cookie_header = user.session_cookie()
    if not cookie_header:
        print("登录成功但未取得 Session Cookie", file=sys.stderr)
        sys.exit(2)

    print("并发 %d 个登录请求抢 seatId=%d (session %d)"
          % (THREADS, seat_id, session_id))
    barrier = threading.Barrier(THREADS)

    def grab():
        client = ApiClient(BASE, cookie_header=cookie_header)
        barrier.wait()
        response = client.call("POST", "/order/lock", {
            "sessionId": session_id,
            "seatIds": [seat_id],
            "requestId": "cc-" + uuid.uuid4().hex[:10]
        })
        with lock:
            results.append(response)

    threads = [threading.Thread(target=grab) for _ in range(THREADS)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()

    ok = [response for response in results if response.get("code") == 0]
    rejected = [response for response in results if response.get("code") != 0]
    print("成功 %d 单，被拒 %d 单" % (len(ok), len(rejected)))
    for response in rejected[:3]:
        print("  被拒原因示例：%s" % response.get("msg"))

    reconcile = admin.call("GET", "/order/admin/reconcile")
    healthy = (
        reconcile.get("code") == 0
        and reconcile["data"]["healthy"]
        and reconcile["data"]["duplicateSales"] == 0
    )

    if ok:
        order = ok[0].get("data") or {}
        if order.get("id"):
            user.call("POST", "/order/%d/cancel" % order["id"])

    if len(ok) == 1 and healthy:
        print("结果：PASS 零重复售出")
    else:
        print("结果：FAIL 成功单数=%d，对账=%s" % (len(ok), reconcile))
        sys.exit(1)


if __name__ == "__main__":
    main()
