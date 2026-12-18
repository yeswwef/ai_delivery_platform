# -*- coding: utf-8 -*-
"""Step 1 并发/幂等验收脚本（可重复执行）。

用法（Git Bash / PowerShell）：
  $env:BASE_URL = "http://127.0.0.1"          # 默认 80 端口（nginx）
  $env:ADMIN_USER = "admin"; $env:ADMIN_PASS = "<admin 口令>"
  $env:USER_NAME = "demo"; $env:USER_PASS = "123456"
  python concurrency_acceptance.py --case all

前置条件（脚本不创建/恢复数据，执行前请用 SQL 准备，执行后自行还原）：
  - demo 用户（user 5）购物车里在 storeId=2 有可结算商品；address_book id=2 属于 user 5。
  - 优惠券用例：把一张 user_coupon（如 id=4）置为 UNUSED、store_id=2、有效期内，且购物车有该券可用的商品。
  - 团购库存用例：选一个 setmeal channel='GROUP' 的 setmealId（如 40），临时把 stock 改小（如 3），清掉 Redis 的 group:stock:{id}。
"""
import argparse
import concurrent.futures
import json
import os
import threading
import time
import urllib.request

BASE = os.environ.get("BASE_URL", "http://127.0.0.1").rstrip("/")
ADMIN_USER = os.environ.get("ADMIN_USER", "admin")
ADMIN_PASS = os.environ.get("ADMIN_PASS", "")
USER_NAME = os.environ.get("USER_NAME", "demo")
USER_PASS = os.environ.get("USER_PASS", "123456")


def post(path, body, token=None, headers=None, timeout=30):
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(BASE + path, data=data, method="POST")
    req.add_header("Content-Type", "application/json;charset=utf-8")
    if token:
        req.add_header("authentication", token)
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except Exception as e:  # noqa: BLE001
        return {"code": -1, "msg": str(e)}


def admin_token():
    r = post("/api/employee/login", {"username": ADMIN_USER, "password": ADMIN_PASS})
    if r.get("code") != 1:
        raise SystemExit("admin 登录失败: %s" % r)
    return r["data"]["token"]


def user_token():
    r = post("/user/user/login/password", {"username": USER_NAME, "password": USER_PASS})
    if r.get("code") != 1:
        raise SystemExit("用户登录失败: %s" % r)
    return r["data"]["token"]


def case_idempotency(utoken, n=10, store_id=2, address_id=2):
    key = "idem-%d" % int(time.time() * 1000)
    body = {"addressBookId": address_id, "payMethod": 1, "storeId": store_id}
    print("\n== 订单幂等：同一 Idempotency-Key，%d 并发 ==" % n)
    with concurrent.futures.ThreadPoolExecutor(max_workers=n) as ex:
        rs = list(ex.map(lambda _: post("/user/order/submit", body, utoken,
                                        {"Idempotency-Key": key}), range(n)))
    ok = [r for r in rs if r.get("code") == 1]
    ids = sorted({r.get("data", {}).get("id") for r in ok})
    print("success=%d distinct_order_ids=%s" % (len(ok), ids))
    if len(ok) != n or len(ids) != 1:
        print("FAIL: 期望 %d 个成功且订单 id 唯一" % n)
        return False
    return True


def case_coupon(utoken, coupon_id, store_id=2, address_id=2):
    print("\n== 优惠券并发占用：2 并发，同一 userCouponId=%s ==" % coupon_id)
    body = {"addressBookId": address_id, "payMethod": 1, "storeId": store_id,
            "userCouponId": coupon_id}

    def one(i):
        key = "idem-coupon-%d-%d" % (int(time.time() * 1000), i)
        return post("/user/order/submit", body, utoken, {"Idempotency-Key": key})

    rs = []
    barrier = threading.Barrier(2)

    def run(i):
        barrier.wait()
        return one(i)

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as ex:
        rs = list(ex.map(run, range(2)))
    for r in rs:
        print("  code=%s msg=%s" % (r.get("code"), r.get("msg")))
    ok = [r for r in rs if r.get("code") == 1]
    msgs = " ".join(str(r.get("msg", "")) for r in rs)
    print("success=%d" % len(ok))
    if len(ok) != 1:
        print("FAIL: 期望恰好 1 个成功")
        return False
    if "占用" not in msgs and "使用" not in msgs:
        print("WARN: 失败原因不是券占用/已使用，请检查券的 store 与有效期")
        return False
    replay = one(99)
    print("  replay code=%s msg=%s" % (replay.get("code"), replay.get("msg")))
    return replay.get("code") != 1


def case_group(utoken, setmeal_id, n=10):
    print("\n== 团购库存并发：setmeal=%s，%d 并发（每个 quantity=1）==" % (setmeal_id, n))
    body = {"setmealId": setmeal_id, "quantity": 1, "remark": "并发验收脚本"}

    def one(_):
        return post("/user/group/order", body, utoken)

    with concurrent.futures.ThreadPoolExecutor(max_workers=n) as ex:
        rs = list(ex.map(one, range(n)))
    ok = [r for r in rs if r.get("code") == 1]
    fails = {}
    for r in rs:
        if r.get("code") != 1:
            m = str(r.get("msg", "unknown"))
            fails[m] = fails.get(m, 0) + 1
    print("success=%d ids=%s fails=%s" % (len(ok), sorted({r.get("data", {}).get("id") for r in ok}), fails))
    if not any("库存不足" in m for m in fails):
        print("WARN: 未出现库存不足，可能 stock 设置过大")
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--case", choices=["all", "idem", "coupon", "group"], default="all")
    ap.add_argument("--coupon-id", type=int, default=int(os.environ.get("COUPON_ID", "4")))
    ap.add_argument("--setmeal-id", type=int, default=int(os.environ.get("SETMEAL_ID", "40")))
    args = ap.parse_args()
    ut = user_token()
    results = []
    if args.case in ("all", "idem"):
        results.append(case_idempotency(ut))
    if args.case in ("all", "coupon"):
        results.append(case_coupon(ut, args.coupon_id))
    if args.case in ("all", "group"):
        results.append(case_group(ut, args.setmeal_id))
    print("\nRESULT:", "PASS" if all(results) else "FAIL")
    raise SystemExit(0 if all(results) else 1)


if __name__ == "__main__":
    main()
