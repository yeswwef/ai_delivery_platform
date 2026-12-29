#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""真香外卖并发验收脚本（可重复运行，所有测试数据自动清理）。

验证两项并发正确性：
1) 下单幂等：10 个并发请求使用同一个 Idempotency-Key，只生成 1 笔订单和 1 条幂等记录。
2) 骑手抢单：20 个不同骑手并发抢同一 PENDING 任务，只有 1 人成功，且只生成 1 条 ACCEPT 事件。

运行前准备：
- 后端已启动（推荐使用新包临时端口，例如 8082），并已连接 MySQL。
- Python 3.9+，安装 pymysql：python -m pip install pymysql
- 数据库连接默认读取 deploy/.env 的 MYSQL_*；也可用命令行参数覆盖。
- 测试仅使用 store_id=1 的在线菜品，不修改任何存量业务数据；临时数据在 finally 中删除。

用法：
    D:\\Python\\python-3.13\\python.exe scripts/tests/verify_concurrency.py --base-url http://127.0.0.1:8082
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import random
import sys
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

import pymysql
from pymysql.cursors import DictCursor

ROOT = Path(__file__).resolve().parents[2]
PASSWORD = "123456"
PASSWORD_HASH = hashlib.sha256(PASSWORD.encode("utf-8")).hexdigest()


def load_env_file(path: Path) -> dict:
    values = {}
    if not path.exists():
        return values
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip().strip('"').strip("'")
    return values


def first(*values, default=None):
    for v in values:
        if v is not None and str(v).strip() != "":
            return v
    return default


def http_json(method: str, url: str, body=None, headers=None, timeout: int = 60):
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method)
    if body is not None:
        req.add_header("Content-Type", "application/json")
    for k, v in (headers or {}).items():
        if v:
            req.add_header(k, v)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw}


def ok_or_raise(status: int, payload: dict, what: str):
    if status != 200 or payload.get("code") != 1:
        raise RuntimeError(f"{what} 失败: HTTP {status} code={payload.get('code')} msg={payload.get('msg')}")
    return payload.get("data")


def main() -> int:
    parser = argparse.ArgumentParser(description="真香外卖并发验收（幂等下单 + 20 骑手抢单）")
    parser.add_argument("--base-url", default="http://127.0.0.1:8082", help="后端地址（不要带 /api 前缀）")
    parser.add_argument("--db-host", default=os.getenv("SKY_DB_HOST"))
    parser.add_argument("--db-port", type=int, default=None)
    parser.add_argument("--db-user", default=os.getenv("SKY_DB_USER"))
    parser.add_argument("--db-password", default=os.getenv("SKY_DB_PASSWORD"))
    parser.add_argument("--db-name", default=os.getenv("SKY_DB_NAME"))
    parser.add_argument("--keep-data", action="store_true", help="失败排查用：保留临时数据（默认清理）")
    args = parser.parse_args()

    env = load_env_file(ROOT / "deploy" / ".env")
    db_host = first(args.db_host, env.get("MYSQL_HOST"), "127.0.0.1")
    db_port = int(first(args.db_port, env.get("MYSQL_PORT"), 3306))
    db_user = first(args.db_user, env.get("MYSQL_USER"), "root")
    db_password = first(args.db_password, env.get("MYSQL_PASSWORD"), "")
    db_name = first(args.db_name, env.get("MYSQL_DATABASE"), "sky_take_out")
    base = args.base_url.rstrip("/")

    conn = pymysql.connect(host=db_host, port=db_port, user=db_user, password=db_password,
                           database=db_name, charset="utf8mb4", cursorclass=DictCursor, autocommit=True)
    cur = conn.cursor()

    # 需要清理的资源
    temp_user_id = None
    temp_address_id = None
    temp_phones = []
    temp_rider_ids = []
    temp_order_ids = []
    temp_task_id = None
    idem_key = None
    test_task_order_id = None

    suffix = f"{int(time.time() * 1000) % 100000000:08d}"
    username = f"ct_user_{suffix}"
    raw_idem = f"ct-idem-{suffix}-{random.randrange(10**8):08d}"
    started = False

    try:
        # 前置检查：门店在营业、有满足起送价的在售菜品
        cur.execute("SELECT id, name, business_status, status, min_delivery_amount FROM store WHERE id=1")
        store = cur.fetchone()
        if not store or store.get("status") != 1:
            raise RuntimeError("store_id=1 不存在或已停用，无法运行并发验收")
        if store.get("business_status") != 1:
            raise RuntimeError("store_id=1 当前不是营业中，无法运行并发验收")
        cur.execute(
            "SELECT id, name, image, price FROM dish WHERE store_id=1 AND status=1 "
            "AND price >= %s ORDER BY id DESC LIMIT 1",
            (store.get("min_delivery_amount") or 0,),
        )
        dish = cur.fetchone()
        if not dish:
            raise RuntimeError("store_id=1 没有满足起送价的在售菜品，无法运行并发验收")

        print(f"[前置] 门店={store['name']} 菜品={dish['name']} 价格={dish['price']} 目标后端={base}")

        # ---------- 阶段 1：10 并发同 Idempotency-Key 下单 ----------
        cur.execute(
            "INSERT INTO user (username, password, name, phone, sex, create_time) "
            "VALUES (%s, %s, %s, %s, '1', NOW())",
            (username, PASSWORD_HASH, "并发验收用户", "13900000010"),
        )
        temp_user_id = cur.lastrowid
        cur.execute(
            "INSERT INTO address_book (user_id, consignee, sex, phone, province_name, city_name, "
            "district_name, detail, label, is_default) VALUES (%s, %s, '1', %s, '福建省', '福州市', '仓山区', %s, '家', 1)",
            (temp_user_id, "并发验收", "13900000010", "并发验收测试地址"),
        )
        temp_address_id = cur.lastrowid
        cur.execute(
            "INSERT INTO shopping_cart (store_id, name, image, user_id, dish_id, dish_flavor, number, amount, create_time) "
            "VALUES (1, %s, %s, %s, %s, NULL, 1, %s, NOW())",
            (dish["name"], dish["image"], temp_user_id, dish["id"], dish["price"]),
        )

        status, payload = http_json("POST", base + "/user/user/login/password",
                                    {"username": username, "password": PASSWORD})
        login = ok_or_raise(status, payload, "临时用户登录")
        user_token = login["token"]
        idem_key = hashlib.sha256(f"{temp_user_id}:order:submit:{raw_idem}".encode("utf-8")).hexdigest()
        submit_body = {
            "addressBookId": temp_address_id,
            "payMethod": 1,
            "remark": "verify_concurrency",
            "deliveryStatus": 1,
            "tablewareNumber": 1,
            "tablewareStatus": 1,
            "packAmount": 1,
            "amount": float(dish["price"]),
            "storeId": 1,
        }

        n_submit = 10
        barrier = threading.Barrier(n_submit)
        outcomes = [None] * n_submit

        def submit_one(i: int):
            try:
                barrier.wait(timeout=20)
                outcomes[i] = http_json("POST", base + "/user/order/submit", submit_body,
                                        headers={"authentication": user_token, "Idempotency-Key": raw_idem})
            except Exception as e:  # noqa: BLE001
                outcomes[i] = (0, {"raw": repr(e)})

        started = True
        threads = [threading.Thread(target=submit_one, args=(i,), daemon=True) for i in range(n_submit)]
        for t in threads:
            t.start()
        for t in threads:
            t.join(timeout=90)

        successes = []
        failures = []
        for i, out in enumerate(outcomes):
            if not out:
                failures.append(f"#{i} 无响应（超时）")
                continue
            st, body = out
            if st == 200 and body.get("code") == 1:
                successes.append(body.get("data") or {})
            else:
                failures.append(f"#{i} HTTP {st} code={body.get('code')} msg={body.get('msg') or body.get('raw')}")

        print(f"[幂等下单] 成功 {len(successes)}/{n_submit}，失败 {len(failures)}")
        if failures:
            for f in failures:
                print("   失败:", f)
        if len(successes) != n_submit:
            raise RuntimeError(f"幂等下单未全部成功：{len(successes)}/{n_submit}")

        order_ids = {s.get("id") for s in successes if s.get("id") is not None}
        order_numbers = {s.get("orderNumber") for s in successes if s.get("orderNumber")}
        print(f"   返回订单 id 集合={sorted(order_ids)} orderNumber 集合={sorted(order_numbers)}")
        if len(order_ids) != 1:
            raise RuntimeError(f"并发幂等返回了多个订单 id：{sorted(order_ids)}")

        order_id = next(iter(order_ids))
        temp_order_ids.append(order_id)
        cur.execute("SELECT COUNT(*) AS c FROM orders WHERE user_id=%s", (temp_user_id,))
        order_count = cur.fetchone()["c"]
        cur.execute("SELECT biz_id FROM idempotency_record WHERE idem_key=%s", (idem_key,))
        rec = cur.fetchone()
        cur.execute("SELECT COUNT(*) AS c FROM order_detail WHERE order_id=%s", (order_id,))
        detail_count = cur.fetchone()["c"]
        print(f"   数据库校验: temp_user 订单数={order_count} 幂等记录 biz_id={rec and rec.get('biz_id')} 订单明细数={detail_count}")
        if order_count != 1:
            raise RuntimeError(f"期望仅 1 笔订单，实际 {order_count}")
        if not rec or rec.get("biz_id") != order_id:
            raise RuntimeError(f"幂等记录缺失或 biz_id 不匹配: {rec}")
        if detail_count < 1:
            raise RuntimeError("订单明细未生成")
        print("[PASS] 10 并发同 Idempotency-Key → 1 笔订单 + 1 条幂等记录")

        # ---------- 阶段 2：20 并发不同骑手抢同一任务 ----------
        # 创建临时订单（已接单 status=3）和待抢配送任务
        order_number = f"CT{suffix}{random.randrange(1000):03d}"
        cur.execute(
            "INSERT INTO orders (store_id, number, status, user_id, address_book_id, order_time, checkout_time, "
            "pay_method, pay_status, amount, total_amount, discount_amount, remark, phone, address, consignee, "
            "pack_amount, tableware_number, tableware_status, biz_type, refund_status, delivery_status) "
            "VALUES (1, %s, 3, %s, %s, NOW(), NOW(), 1, 1, 0.01, 0.01, 0.00, 'verify_concurrency', %s, %s, %s, 1, 1, 1, 1, 0, 1)",
            (order_number, temp_user_id, temp_address_id, "13900000010", "并发验收测试地址", "并发验收"),
        )
        test_task_order_id = cur.lastrowid
        temp_order_ids.append(test_task_order_id)

        cur.execute(
            "INSERT INTO delivery_task (order_id, order_number, store_id, pickup_addr, drop_addr, "
            "customer_name, customer_phone, items_summary, delivery_fee, called_at, status) "
            "VALUES (%s, %s, 1, %s, %s, %s, %s, %s, 6.00, NOW(), 'PENDING')",
            (test_task_order_id, order_number, store["name"] + " 测试取餐点", "并发验收测试送达地址",
             "并发验收", "13900000010", "并发测试菜品x1"),
        )
        temp_task_id = cur.lastrowid

        n_riders = 20
        base_digits = int(time.time() * 1000) % 100000000
        rider_tokens = []
        for i in range(n_riders):
            phone = "139" + f"{(base_digits + i) % 100000000:08d}"
            temp_phones.append(phone)
            cur.execute(
                "INSERT INTO rider (phone, password_hash, name, store_id, status, enabled, "
                "health_cert_status, health_cert_expire, training_passed, active_tasks, max_concurrent, balance, token_version) "
                "VALUES (%s, %s, %s, 1, 'ONLINE', 1, 'APPROVED', DATE_ADD(CURDATE(), INTERVAL 1 YEAR), 1, 0, 3, 0, 0)",
                (phone, "{sha256}" + PASSWORD_HASH, f"并发验收骑手{i + 1:02d}"),
            )
            temp_rider_ids.append(cur.lastrowid)

        for i, phone in enumerate(temp_phones):
            st, body = http_json("POST", base + "/rider/auth/login", {"phone": phone, "password": PASSWORD})
            data = ok_or_raise(st, body, f"临时骑手{i + 1}登录")
            rider_tokens.append(data["token"])

        task_barrier = threading.Barrier(n_riders)
        accept_outcomes = [None] * n_riders

        def accept_one(i: int):
            try:
                task_barrier.wait(timeout=20)
                accept_outcomes[i] = http_json(
                    "POST", base + f"/rider/tasks/{temp_task_id}/accept",
                    headers={"rider-token": rider_tokens[i]},
                )
            except Exception as e:  # noqa: BLE001
                accept_outcomes[i] = (0, {"raw": repr(e)})

        threads = [threading.Thread(target=accept_one, args=(i,), daemon=True) for i in range(n_riders)]
        for t in threads:
            t.start()
        for t in threads:
            t.join(timeout=90)

        success_indices = []
        accept_failures = []
        for i, out in enumerate(accept_outcomes):
            if not out:
                accept_failures.append(f"骑手#{i + 1} 无响应（超时）")
                continue
            st, body = out
            if st == 200 and body.get("code") == 1:
                success_indices.append(i)
            else:
                accept_failures.append(f"骑手#{i + 1} HTTP {st} code={body.get('code')} msg={body.get('msg') or body.get('raw')}")

        print(f"[骑手抢单] 成功 {len(success_indices)}/{n_riders}，失败 {len(accept_failures)}")
        if len(success_indices) != 1:
            for f in accept_failures[:8]:
                print("   失败样例:", f)
            raise RuntimeError(f"期望恰好 1 名骑手抢单成功，实际 {len(success_indices)}")

        winner_rider_id = temp_rider_ids[success_indices[0]]
        cur.execute("SELECT status, rider_id FROM delivery_task WHERE id=%s", (temp_task_id,))
        task = cur.fetchone()
        cur.execute(
            "SELECT COUNT(*) AS c FROM delivery_task_event WHERE task_id=%s AND event='ACCEPT'",
            (temp_task_id,),
        )
        accept_events = cur.fetchone()["c"]
        cur.execute("SELECT COUNT(*) AS c FROM rider WHERE id IN (%s) AND active_tasks=1" % ",".join(["%s"] * n_riders),
                    tuple(temp_rider_ids))
        active_count = cur.fetchone()["c"]
        print(f"   数据库校验: task.status={task['status']} task.rider_id={task['rider_id']} "
              f"成功骑手 id={winner_rider_id} ACCEPT事件数={accept_events} active_tasks=1 的临时骑手数={active_count}")
        if task["status"] != "ACCEPTED" or task["rider_id"] != winner_rider_id:
            raise RuntimeError("任务最终状态或骑手 id 与唯一成功结果不一致")
        if accept_events != 1:
            raise RuntimeError(f"期望 1 条 ACCEPT 事件，实际 {accept_events}")
        if active_count != 1:
            raise RuntimeError(f"期望仅 1 名临时骑手 active_tasks=1，实际 {active_count}")
        print("[PASS] 20 并发不同骑手抢同一任务 → 1 人成功 + 1 条 ACCEPT 事件")

        print("\n===== 并发验收全部通过 =====")
        print("1) 10 并发同 Idempotency-Key：返回同一订单，orders 仅 1 笔，idempotency_record.biz_id 对应订单。")
        print("2) 20 并发不同骑手抢单：仅 1 人 ACCEPTED，delivery_task_event 仅 1 条 ACCEPT。")
        return 0
    except Exception as e:
        print(f"\n[FAIL] {e}")
        return 1
    finally:
        # 注意：清理任何尝试后产生的测试数据
        if not args.keep_data:
            try:
                if temp_task_id:
                    cur.execute("DELETE FROM delivery_task_event WHERE task_id=%s", (temp_task_id,))
                    cur.execute("DELETE FROM delivery_task WHERE id=%s", (temp_task_id,))
                for oid in set(x for x in temp_order_ids if x):
                    cur.execute("DELETE FROM order_detail WHERE order_id=%s", (oid,))
                    cur.execute("DELETE FROM orders WHERE id=%s", (oid,))
                if idem_key:
                    cur.execute("DELETE FROM idempotency_record WHERE idem_key=%s", (idem_key,))
                if temp_user_id:
                    cur.execute("DELETE FROM shopping_cart WHERE user_id=%s", (temp_user_id,))
                    cur.execute("DELETE FROM address_book WHERE user_id=%s", (temp_user_id,))
                    cur.execute("DELETE FROM user WHERE id=%s", (temp_user_id,))
                if temp_rider_ids:
                    ph = ",".join(["%s"] * len(temp_rider_ids))
                    cur.execute(f"DELETE FROM rider WHERE id IN ({ph})", tuple(temp_rider_ids))
                print("[清理] 临时用户/地址/购物车/订单/任务/事件/幂等记录/骑手已删除")
            except Exception as ce:
                print(f"[清理失败] {ce}")
        else:
            print("[保留数据] --keep-data，已跳过清理；临时数据 ids=",
                  {"user": temp_user_id, "address": temp_address_id, "riders": temp_rider_ids,
                   "orders": temp_order_ids, "task": temp_task_id, "idem_key": idem_key})
        try:
            cur.close()
            conn.close()
        except Exception:
            pass


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        try:
            sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass
    sys.exit(main())
