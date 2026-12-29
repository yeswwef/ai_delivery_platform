# 并发验收脚本

本目录存放可重复运行的并发正确性测试脚本（不是性能压测）。

## verify_concurrency.py

验证两件在简历/报告中会反复引用的事情：

1. **下单幂等**：10 个并发请求携带同一个 `Idempotency-Key` 调用 `POST /user/order/submit`，应全部返回同一订单，并且数据库只有 1 笔 `orders` 记录 + 1 条 `idempotency_record` 指向该订单。
2. **骑手抢单**：20 个不同的临时骑手并发调用 `POST /rider/tasks/{id}/accept` 抢同一个 `PENDING` 配送任务，应仅 1 人成功，任务只被 1 人抢到，且 `delivery_task_event` 只有 1 条 `ACCEPT` 记录。

### 前置条件

- 后端已启动。建议使用包含幂等下单与 V47/V48 履约接口的新包，比如临时端口 `8082`；也可以指向 `8080`（需确认运行的是新包）。
- Python 3.9+（本项目验证使用 `D:\Python\python-3.13\python.exe`），并安装 `pymysql`：

  ```powershell
  & 'D:\Python\python-3.13\python.exe' -m pip install pymysql
  ```

- 数据库连接默认读取仓库根目录 `deploy/.env` 中的 `MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PASSWORD / MYSQL_DATABASE`；也可用命令行参数覆盖。
- 门店 `store_id=1` 处于营业中、存在满足起送价且状态为在售的菜品。

### 运行

```powershell
& 'D:\Python\python-3.13\python.exe' scripts/tests/verify_concurrency.py --base-url http://127.0.0.1:8082
```

可选参数：

- `--keep-data`：失败排查时保留本次临时数据（否则脚本在 `finally` 中自动清理）。
- `--db-host / --db-port / --db-user / --db-password / --db-name`：覆盖数据库连接。

### 脚本会创建并清理哪些数据

每次运行都会创建带唯一后缀的临时数据，结束后在 `finally` 中删除：

- 1 个临时用户 + 1 条地址 + 1 条购物车记录（用于幂等下单）
- 1 笔测试订单 + 1 条 `delivery_task`（用于并发抢单）
- 20 个临时骑手（APPROVED、培训通过、ONLINE，密码 `{sha256}` 哈希）

清理包括：`delivery_task_event`、`delivery_task`、`order_detail`、`orders`、`idempotency_record`、`shopping_cart`、`address_book`、`user`、`rider` 中本次创建的记录。不会修改任何存量订单、骑手、门店或菜品。

### 成功输出样例

```text
[PASS] 10 并发同 Idempotency-Key → 1 笔订单 + 1 条幂等记录
[PASS] 20 并发不同骑手抢同一任务 → 1 人成功 + 1 条 ACCEPT 事件

===== 并发验收全部通过 =====
```

> 说明：这是并发**正确性**验证（幂等/CAS），不是压测；评估 QPS、P95、错误率和锁等待需要另做性能压测。
