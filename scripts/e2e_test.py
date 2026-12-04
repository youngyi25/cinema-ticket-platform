#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
星河影城票务平台 · 端到端验证脚本（只依赖标准库）

用法：
    1) 先启动 Redis 与应用（见 README）
    2) 设置本地测试账号环境变量：
       CINEMA_USER_USERNAME / CINEMA_USER_PASSWORD
       CINEMA_ADMIN_USERNAME / CINEMA_ADMIN_PASSWORD
    3) python scripts/e2e_test.py [base_url]

覆盖场景：
    座位图三态 / 连座推荐 / 幂等下单 / 同座竞争 / 支付出票 /
    重复售出校验 / 退票手续费 / 改签（补款与退款）/ 排片冲突 / 对账
"""
import datetime
import sys
import urllib.parse
import uuid

from e2e_common import ApiClient, create_ephemeral_user, login_from_env, resolve_credentials

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:8080"
PASS, FAIL = [], []


def check(name, cond, detail=""):
    if cond:
        PASS.append(name)
        print("  [PASS] %s %s" % (name, detail))
    else:
        FAIL.append(name)
        print("  [FAIL] %s %s" % (name, detail))


def seatmap(client, session_id, need=3):
    return client.call("GET", "/session/%d/seatmap?need=%d" % (session_id, need))


def pick(sm, count=2, preferred_row=None):
    rows = sm["data"]["rows"]
    ordered_rows = sorted(rows, key=lambda row: row["rowNo"])
    if preferred_row is not None:
        ordered_rows.sort(key=lambda row: abs(row["rowNo"] - preferred_row))
    for row in ordered_rows:
        free = sorted((seat for seat in row["seats"] if seat["status"] == 0),
                      key=lambda seat: seat["colNo"])
        for index in range(len(free) - count + 1):
            chunk = free[index:index + count]
            if all(chunk[i]["colNo"] + 1 == chunk[i + 1]["colNo"]
                   for i in range(count - 1)):
                return [seat["seatId"] for seat in chunk]
    raise RuntimeError("找不到连续空位")


def status_of(sm, seat_ids):
    wanted = set(seat_ids)
    return [seat["status"] for row in sm["data"]["rows"] for seat in row["seats"]
            if seat["seatId"] in wanted]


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


def main():
    resolve_credentials("CINEMA_USER")
    resolve_credentials("CINEMA_ADMIN")

    user = ApiClient(BASE)
    admin = ApiClient(BASE)
    try:
        login_from_env(user, "CINEMA_USER")
        admin_me = login_from_env(admin, "CINEMA_ADMIN")
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(2)
    check("管理员角色生效", admin_me.get("data", {}).get("role") == "ADMIN")

    cinema_response = user.call("GET", "/cinema/list")
    check("影院列表可用", cinema_response.get("code") == 0 and bool(cinema_response.get("data")))
    if cinema_response.get("code") != 0 or not cinema_response.get("data"):
        sys.exit(1)
    cinema = cinema_response["data"][0]
    cinema_id = cinema["id"]

    hall_response = user.call("GET", "/cinema/%d/halls" % cinema_id)
    halls = {hall["id"]: hall for hall in hall_response.get("data") or []}
    sessions = list_upcoming_sessions(user, cinema_id)
    if not sessions:
        print("没有可售场次，请先创建排片。", file=sys.stderr)
        sys.exit(2)

    normal_session = next(
        (item for item in sessions
         if halls.get(item["hallId"], {}).get("hallType") == 1),
        sessions[0])
    imax_session = next(
        (item for item in sessions
         if halls.get(item["hallId"], {}).get("hallType") == 3),
        None)
    normal_hall = halls[normal_session["hallId"]]

    print("== 1. 座位图与连座推荐 ==")
    sm = seatmap(user, normal_session["id"], 3)
    check("座位图按影厅行列返回",
          sm.get("code") == 0
          and len(sm["data"]["rows"]) == normal_hall["rowCount"]
          and sm["data"]["colCount"] == normal_hall["colCount"],
          "rows=%s cols=%s" % (
              len(sm.get("data", {}).get("rows", [])),
              sm.get("data", {}).get("colCount")))
    check("连座推荐非空", len(sm.get("data", {}).get("recommend") or []) > 0,
          str((sm.get("data", {}).get("recommend") or [])[:1]))
    rec_cols = sm["data"]["recommend"][0]
    rec_row = sm["data"]["recommendRows"][0]
    rec_seats = [seat["seatId"] for seat in sm["data"]["rows"][rec_row - 1]["seats"]
                 if seat["colNo"] in rec_cols]
    check("推荐座位可定位", len(rec_seats) == 3,
          "row=%d cols=%s" % (rec_row, rec_cols))
    check("分区价格存在",
          next(seat for seat in sm["data"]["rows"][0]["seats"]).get("price") is not None)

    print("== 2. 会话身份与幂等下单 ==")
    other = create_ephemeral_user(admin, BASE, "端到端陪跑")
    request_id = "e2e-" + uuid.uuid4().hex[:8]
    first = user.call("POST", "/order/lock", {
        "sessionId": normal_session["id"],
        "seatIds": rec_seats,
        "requestId": request_id
    })
    check("首次下单成功", first.get("code") == 0, first.get("msg", ""))
    order_no = first["data"]["orderNo"] if first.get("code") == 0 else None
    check("订单状态待支付", first.get("code") == 0 and first["data"]["status"] == 10,
          "payAmount=%s" % (first["data"]["payAmount"] if order_no else "-"))

    repeated = user.call("POST", "/order/lock", {
        "sessionId": normal_session["id"],
        "seatIds": rec_seats,
        "requestId": request_id
    })
    check("同 requestId 幂等返回同单",
          repeated.get("code") == 0 and repeated["data"]["orderNo"] == order_no)

    competitor = other.call("POST", "/order/lock", {
        "sessionId": normal_session["id"],
        "seatIds": rec_seats,
        "requestId": "e2e-" + uuid.uuid4().hex[:8]
    })
    check("他人抢同座位被拒",
          competitor.get("code") != 0 and "已被" in competitor.get("msg", ""),
          competitor.get("msg", ""))

    another_seat = next(
        seat["seatId"] for row in sm["data"]["rows"] for seat in row["seats"]
        if seat["status"] == 0 and seat["seatId"] not in rec_seats)
    extra = user.call("POST", "/order/lock", {
        "sessionId": normal_session["id"],
        "seatIds": [another_seat],
        "requestId": "e2e-" + uuid.uuid4().hex[:8]
    })
    check("同场次未支付订单限制",
          extra.get("code") != 0 and "未支付订单" in extra.get("msg", ""),
          extra.get("msg", ""))

    print("== 3. 支付回调与出票 ==")
    payment = user.call("POST", "/payment/%s/pay" % order_no)
    check("模拟支付成功", payment.get("code") == 0, payment.get("msg", ""))
    order = user.call("GET", "/order/no/%s" % order_no)
    check("订单已出票(30)",
          order.get("code") == 0 and order["data"]["status"] == 30,
          "tickets=%d" % len(order.get("data", {}).get("tickets") or []))
    check("票面含取票码",
          bool(order.get("data", {}).get("tickets"))
          and bool(order["data"]["tickets"][0]["verifyCode"]))
    sold_map = seatmap(user, normal_session["id"], 3)
    check("座位变为已售(2)",
          all(status == 2 for status in status_of(sold_map, rec_seats)),
          str(status_of(sold_map, rec_seats)))
    duplicate = user.call("POST", "/payment/%s/pay" % order_no)
    check("重复支付回调幂等", duplicate.get("code") == 0, duplicate.get("msg", ""))

    print("== 4. 退票（阶梯手续费） ==")
    refund = user.call(
        "POST", "/order/%d/refund?reason=%s"
        % (order["data"]["id"], urllib.parse.quote("临时有事")))
    check("退票成功", refund.get("code") == 0, refund.get("msg", ""))
    if refund.get("code") == 0:
        start_at = datetime.datetime.fromisoformat(normal_session["startTime"])
        hours_before = (start_at - datetime.datetime.now()).total_seconds() / 3600
        expected_rate = 0.0 if hours_before >= 24 else (0.1 if hours_before >= 2 else 0.3)
        check("退票手续费匹配距开场阶梯",
              abs(float(refund["data"]["feeRate"]) - expected_rate) < 1e-9,
              "hours=%.2f feeRate=%s fee=%s refund=%s" % (
                  hours_before,
                  refund["data"]["feeRate"],
                  refund["data"]["fee"],
                  refund["data"]["refundAmount"]))
    refunded_order = user.call("GET", "/order/no/%s" % order_no)
    check("订单已退票(60)", refunded_order["data"]["status"] == 60)
    released_map = seatmap(user, normal_session["id"], 3)
    check("退票后座位释放",
          all(status == 0 for status in status_of(released_map, rec_seats)),
          str(status_of(released_map, rec_seats)))

    print("== 5. 改签（补款 → 确认） ==")
    change_seats = pick(released_map, 2, normal_hall["rowCount"] // 2)
    change_order = user.call("POST", "/order/lock", {
        "sessionId": normal_session["id"],
        "seatIds": change_seats,
        "requestId": "e2e-" + uuid.uuid4().hex[:8]
    })
    check("改签前建单", change_order.get("code") == 0, change_order.get("msg", ""))
    order_to_change = change_order["data"]
    user.call("POST", "/payment/%s/pay" % order_to_change["orderNo"])

    if imax_session is None or imax_session["id"] == normal_session["id"]:
        print("缺少高票价 IMAX 场次，跳过补差价改签验证。", file=sys.stderr)
        sys.exit(2)
    imax_map = seatmap(user, imax_session["id"], 2)
    imax_seats = pick(imax_map, 2)
    change = user.call("POST", "/order/change", {
        "orderId": order_to_change["id"],
        "newSessionId": imax_session["id"],
        "newSeatIds": imax_seats
    })
    check("改签需补款",
          change.get("code") == 0 and change["data"]["needPay"] is True,
          "diff=%s" % (change.get("data", {}).get("diffAmount")
                       if change.get("code") == 0 else change.get("msg")))
    if change.get("code") == 0 and change["data"]["needPay"]:
        confirm = user.call("POST", "/order/change/%d/pay" % change["data"]["changeId"])
        check("补款后改签生效", confirm.get("code") == 0, confirm.get("msg", ""))
        changed_order = user.call("GET", "/order/%d" % order_to_change["id"])
        check("订单已改签(70)", changed_order["data"]["status"] == 70,
              "newSession=%s" % changed_order["data"]["sessionId"])
        check("新场次座位已售",
              all(status == 2
                  for status in status_of(seatmap(user, imax_session["id"], 2), imax_seats)))
        check("旧座位已释放",
              all(status == 0
                  for status in status_of(seatmap(user, normal_session["id"], 2), change_seats)))

    print("== 6. 排片冲突检测 ==")
    conflict = admin.call("POST", "/session", {
        "cinemaId": cinema_id,
        "hallId": normal_session["hallId"],
        "movieId": normal_session["movieId"],
        "startTime": normal_session["startTime"],
        "basePrice": 45.00
    })
    check("时间重叠被拒",
          conflict.get("code") != 0 and "冲突" in conflict.get("msg", ""),
          conflict.get("msg", ""))

    batch_date = datetime.date.today() + datetime.timedelta(days=30 + uuid.uuid4().int % 300)
    movies = user.call("GET", "/movie/list").get("data") or []
    if len(movies) < 2:
        print("至少需要两部影片才能验证批量排片。", file=sys.stderr)
        sys.exit(2)
    batch_hall_id = normal_session["hallId"]
    batch = admin.call("POST", "/session/batch", {"sessions": [
        {"cinemaId": cinema_id, "hallId": batch_hall_id, "movieId": movies[0]["id"],
         "startTime": batch_date.isoformat() + " 10:00:00", "basePrice": 60.00},
        {"cinemaId": cinema_id, "hallId": batch_hall_id, "movieId": movies[0]["id"],
         "startTime": batch_date.isoformat() + " 11:00:00", "basePrice": 60.00}
    ]})
    check("批内自检拦住自身冲突",
          batch.get("code") != 0 and "批内自检" in batch.get("msg", ""),
          batch.get("msg", ""))

    batch2 = admin.call("POST", "/session/batch", {"sessions": [
        {"cinemaId": cinema_id, "hallId": batch_hall_id, "movieId": movies[0]["id"],
         "startTime": batch_date.isoformat() + " 10:00:00", "basePrice": 60.00},
        {"cinemaId": cinema_id, "hallId": batch_hall_id, "movieId": movies[1]["id"],
         "startTime": batch_date.isoformat() + " 18:00:00", "basePrice": 55.00}
    ]})
    check("合法批量排片成功",
          batch2.get("code") == 0 and len(batch2.get("data") or []) == 2,
          batch2.get("msg", ""))

    print("== 7. 动态定价与对账 ==")
    preview = user.call("GET", "/price/preview?sessionId=%d" % imax_session["id"])
    check("分区价格不同",
          preview.get("code") == 0
          and preview["data"]["B"] > preview["data"]["C"],
          str(preview.get("data")))
    reconcile = admin.call("GET", "/order/admin/reconcile")
    check("最终对账健康",
          reconcile.get("code") == 0 and reconcile["data"]["healthy"],
          str(reconcile.get("data")))

    print("\n结果：PASS=%d FAIL=%d" % (len(PASS), len(FAIL)))
    if FAIL:
        print("失败项：" + ", ".join(FAIL))
        sys.exit(1)


if __name__ == "__main__":
    main()
