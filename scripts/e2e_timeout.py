#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
超时释放与「支付 / 释放撞车」验证（文档 4.1 / 4.2 / 4.3）

前置：
    1) 启用 Session 登录，并设置 CINEMA_ADMIN_USERNAME / CINEMA_ADMIN_PASSWORD
    2) 以 1 分钟锁座超时启动应用：
       java -jar cinema-app/target/cinema-app.jar --server.port=8080 \
            --cinema.order.lock-timeout-minutes=1

场景：
    A. 未支付 → 到期自动释放（订单 90，座位回到可售）
    B. 先支付 → 释放任务 CAS 影响 0 行，座位保留（订单 30，票存在）
    C. 已释放后再支付 → 回调 CAS 失败 → 立即退款（订单仍 90，产生退款流水）
"""
import datetime
import sys
import time
import uuid

from e2e_common import ApiClient, create_ephemeral_user, login_from_env, resolve_credentials

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:8080"
PASS, FAIL = [], []


def check(name, cond, detail=""):
    (PASS if cond else FAIL).append(name)
    print("  [%s] %s %s" % ("PASS" if cond else "FAIL", name, detail))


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
    raise RuntimeError("场次 %d 没有空闲座位" % session_id)


def status_of(client, session_id, seat_ids):
    response = client.call("GET", "/session/%d/seatmap?need=1" % session_id)
    wanted = set(seat_ids)
    return [seat["status"] for row in response["data"]["rows"]
            for seat in row["seats"] if seat["seatId"] in wanted]


def main():
    resolve_credentials("CINEMA_ADMIN")
    admin = ApiClient(BASE)
    try:
        admin_me = login_from_env(admin, "CINEMA_ADMIN")
        if admin_me.get("data", {}).get("role") != "ADMIN":
            raise RuntimeError("CINEMA_ADMIN 账号不是管理员")
        user = create_ephemeral_user(admin, BASE, "超时验证用户")
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(2)

    cinema_response = user.call("GET", "/cinema/list")
    if cinema_response.get("code") != 0 or not cinema_response.get("data"):
        print("影院列表不可用", file=sys.stderr)
        sys.exit(2)
    cinema_id = cinema_response["data"][0]["id"]
    sessions = list_upcoming_sessions(user, cinema_id)
    if len(sessions) < 3:
        print("至少需要 3 个可售场次才能验证支付/释放撞车。", file=sys.stderr)
        sys.exit(2)

    session_a, session_b, session_c = sessions[:3]
    a_seats = [free_seat(user, session_a["id"])]
    b_seats = [free_seat(user, session_b["id"])]
    c_seats = [free_seat(user, session_c["id"])]

    print("== A. 未支付订单超时释放 ==")
    order_a_resp = user.call("POST", "/order/lock", {
        "sessionId": session_a["id"],
        "seatIds": a_seats,
        "requestId": "to-a-" + uuid.uuid4().hex[:6]
    })
    check("A 建单成功", order_a_resp.get("code") == 0, order_a_resp.get("msg", ""))
    order_a = order_a_resp["data"]

    print("== B. 先支付，再等释放任务（CAS 应影响 0 行） ==")
    order_b_resp = user.call("POST", "/order/lock", {
        "sessionId": session_b["id"],
        "seatIds": b_seats,
        "requestId": "to-b-" + uuid.uuid4().hex[:6]
    })
    check("B 建单成功", order_b_resp.get("code") == 0, order_b_resp.get("msg", ""))
    order_b = order_b_resp["data"]
    pay_b = user.call("POST", "/payment/%s/pay" % order_b["orderNo"])
    check("B 支付成功", pay_b.get("code") == 0, pay_b.get("msg", ""))

    print("== C. 先让它超时，再支付（应触发退款） ==")
    order_c_resp = user.call("POST", "/order/lock", {
        "sessionId": session_c["id"],
        "seatIds": c_seats,
        "requestId": "to-c-" + uuid.uuid4().hex[:6]
    })
    check("C 建单成功", order_c_resp.get("code") == 0, order_c_resp.get("msg", ""))
    order_c = order_c_resp["data"]

    print("... 等待 75 秒（锁座超时 1 分钟 + 余量）")
    time.sleep(75)

    order_a_after = user.call("GET", "/order/%d" % order_a["id"])["data"]
    check("A 订单已取消(90)", order_a_after["status"] == 90,
          "status=%s" % order_a_after["status"])
    check("A 座位已释放",
          all(status == 0 for status in status_of(user, session_a["id"], a_seats)),
          str(status_of(user, session_a["id"], a_seats)))

    order_b_after = user.call("GET", "/order/%d" % order_b["id"])["data"]
    check("B 订单仍为已出票(30)", order_b_after["status"] == 30,
          "status=%s" % order_b_after["status"])
    check("B 座位保持已售",
          all(status == 2 for status in status_of(user, session_b["id"], b_seats)),
          str(status_of(user, session_b["id"], b_seats)))
    check("B 票未丢失", len(order_b_after.get("tickets") or []) == 1)

    order_c_after = user.call("GET", "/order/%d" % order_c["id"])["data"]
    check("C 订单已取消(90)", order_c_after["status"] == 90,
          "status=%s" % order_c_after["status"])
    pay_c = user.call("POST", "/payment/%s/pay" % order_c["orderNo"])
    check("C 支付被拒并提示退款",
          pay_c.get("code") == 0
          and "退回" in (pay_c.get("data") or pay_c.get("msg") or ""),
          pay_c.get("data") or pay_c.get("msg") or "")
    refunds = user.call("GET", "/payment/refund/%s" % order_c["orderNo"])
    check("C 已生成退款流水",
          refunds.get("code") == 0 and len(refunds.get("data") or []) == 1,
          str(refunds["data"][0]["amount"])
          if refunds.get("code") == 0 and refunds.get("data") else "-")
    order_c_final = user.call("GET", "/order/%d" % order_c["id"])["data"]
    check("C 订单未被改成已支付", order_c_final["status"] == 90,
          "status=%s" % order_c_final["status"])

    reconcile = admin.call("GET", "/order/admin/reconcile")
    check("对账健康",
          reconcile.get("code") == 0 and reconcile["data"]["healthy"],
          str(reconcile.get("data")))

    print("\n结果：PASS=%d FAIL=%d" % (len(PASS), len(FAIL)))
    if FAIL:
        print("失败项：" + ", ".join(FAIL))
        sys.exit(1)


if __name__ == "__main__":
    main()
