# 02 · 商品、购物车、订单、支付与库存

> 交易域是项目最容易被面试官追问的部分：价格怎么算、库存怎么扣、重复下单怎么防、支付回调怎么保证不重复。

---

## 1. 模块目标与边界

覆盖“从看菜单到支付成功”的完整链路：

```text
门店/菜单 → 购物车 → 价格预览 → 创建订单 → 锁库存 → 支付 → 支付回调 → 待履约
                                      └→ 超时取消 → 释放库存/优惠券
```

**边界**：

- 负责订单创建、金额计算、库存预占、支付单、优惠券。
- 不负责商家接单后的履约状态（下一章）。
- 不直接在 Controller 里扣库存；所有入口走 `TradeApplicationService`。

---

## 2. 功能清单

### 2.1 商品与门店

- 门店列表/详情/营业状态。
- 分类、菜品、规格（SKU）、套餐、上下架。
- 菜单缓存、搜索、图片上传。
- 库存查询与调整（商家）。

### 2.2 购物车

- 加购、改数量、删除、清空。
- 跨门店校验：一个购物车只能一个门店。
- 失效商品提示（下架/售罄/价格变化）。

### 2.3 订单

- 价格预览：商品小计、配送费、优惠券、活动、应付。
- 创建订单：幂等、库存预占、订单快照、Outbox 事件。
- 订单列表/详情、取消、超时关闭。
- 状态机与非法迁移拦截。

### 2.4 支付与退款

- 创建支付单、模拟支付/微信支付沙箱。
- 回调验签、金额校验、幂等。
- 退款、部分退款、退款回调、对账。

### 2.5 优惠券

- 券模板、领取、可用券查询、锁定、核销、释放。
- 叠加规则、门槛、有效期、每人限领。

---

## 3. 接口清单

### 3.1 用户侧

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/stores?lat=&lng=&keyword=` | 附近门店 |
| GET | `/stores/{id}/menu` | 门店菜单（分类+菜品+SKU+库存） |
| GET | `/dishes/{id}` | 菜品详情 |
| GET | `/cart` | 当前购物车 |
| POST | `/cart/items` | 加购 `{skuId, qty}` |
| PATCH | `/cart/items/{id}` | 改数量 |
| DELETE | `/cart/items/{id}` | 删除 |
| DELETE | `/cart` | 清空 |
| POST | `/orders/preview` | 价格预览，不锁库存 |
| POST | `/orders` | 创建订单，需 `Idempotency-Key` |
| GET | `/orders?status=&page=&size=` | 我的订单 |
| GET | `/orders/{id}` | 订单详情 |
| POST | `/orders/{id}/cancel` | 取消未支付/待接单订单 |
| POST | `/orders/{id}/pay` | 创建支付单，返回支付参数 |
| POST | `/orders/{id}/refund` | 申请退款 |
| GET | `/coupons` | 可领取券 |
| POST | `/coupons/{templateId}/claim` | 领券 |
| GET | `/coupons/available?amount=` | 当前订单可用券 |

### 3.2 商家侧

| 方法 | 路径 | 权限 |
|---|---|---|
| POST | `/admin/dishes` | `menu:write` |
| PUT | `/admin/dishes/{id}` | `menu:write` |
| PATCH | `/admin/dishes/{id}/status` | `menu:write` |
| POST | `/admin/stock/adjust` | `stock:write` |
| GET | `/admin/orders?status=` | `order:read` |
| POST | `/admin/coupons` | `coupon:write` |

### 3.3 支付回调

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/payments/callback/wechat` | public，必须验签 + 幂等 |

---

## 4. 数据模型

```sql
store(id, name, address, lat, lng, status, open_at, close_at)

category(id, store_id, name, sort, status)

dish(id, store_id, category_id, name, description,
     image_url, status, sort, created_at)

dish_sku(id, dish_id, name, price_cent, status)

stock(
  sku_id PRIMARY KEY,
  available INT NOT NULL,
  reserved INT NOT NULL DEFAULT 0,
  sold INT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 0
)

cart_item(id, account_id, store_id, sku_id, qty, created_at,
          UNIQUE(account_id, sku_id))

orders(
  id, order_no, account_id, store_id, status,
  total_cent, discount_cent, delivery_cent, pay_cent,
  coupon_id, idempotency_key, version,
  created_at, paid_at, cancelled_at, expired_at
)

order_item(
  id, order_id, sku_id, dish_name, sku_name,
  price_cent, qty, amount_cent
)

payment(
  id, payment_no, order_id, channel, amount_cent, status,
  provider_txn_id, callback_at, created_at,
  UNIQUE(provider_txn_id)
)

refund(
  id, refund_no, order_id, payment_id, amount_cent, status,
  reason, provider_refund_id, created_at
)

coupon_template(
  id, name, type, threshold_cent, discount_cent, discount_rate,
  total, per_user_limit, valid_from, valid_to, status
)

user_coupon(
  id, account_id, template_id, status, order_id,
  claimed_at, used_at, expire_at,
  UNIQUE(account_id, template_id, claim_seq)
)

outbox_event(
  id, aggregate_type, aggregate_id, event_type,
  payload_json, status, retry_count, next_retry_at, created_at
)
```

关键索引：

- `orders(account_id, created_at)`、`orders(store_id, status)`、`orders(order_no)` 唯一。
- `payment(order_id)`、`payment(provider_txn_id)` 唯一。
- `user_coupon(account_id, status, expire_at)`。
- `outbox_event(status, next_retry_at)`。

---

## 5. 核心链路

### 5.1 价格预览

```text
购物车 → 校验门店/菜品状态 → 商品小计
      → 配送费规则
      → 优惠券试算（不锁定）
      → 活动/满减
      → 返回明细（每一项都要可解释）
```

金额全部用 `long` 分。预览不锁库存、不锁券，允许与下单时存在差异；下单时必须重新计算并校验。

### 5.2 创建订单（最关键）

```text
1. 鉴权 + Idempotency-Key
2. 校验购物车、门店营业、菜品上架
3. 重新计算价格（不信任前端金额）
4. Redis Lua 预扣库存（按 SKU 原子扣减）
5. DB 事务：
   a. UPDATE stock SET available=available-?, reserved=reserved+?
      WHERE sku_id=? AND available>=?
   b. INSERT orders / order_item（快照）
   c. 锁定优惠券（条件更新）
   d. INSERT outbox_event(OrderCreated)
6. 事务提交
7. 若任一步失败：补偿 Redis 库存；返回明确错误
8. Outbox 轮询器把事件投递到 Redis Stream
```

**为什么 Redis 和 DB 都要做？**

- Redis Lua 负责高并发下的快速拦截，避免请求全部打到数据库。
- DB 条件更新是最终正确性边界，防止 Redis 丢数据/被清空导致超卖。
- 两者不一致时，用补偿 + 定时对账修复。

### 5.3 支付回调

```text
微信回调
  → 验签（平台证书/APIv3 key）
  → 解密 resource
  → 校验金额、商户号、订单号
  → 按 provider_txn_id 幂等
  → 更新 payment=SUCCESS + orders=PAID（同一事务）
  → 写 Outbox(OrderPaid)
  → 返回成功
```

绝不能：

- 信任前端“我已支付”的请求。
- 只按订单号更新，不校验金额。
- 回调处理失败却返回成功（微信不会再重试）。

### 5.4 超时取消

- 下单时写 `expired_at = now + 15min`。
- 定时任务扫描 `status=PENDING_PAYMENT AND expired_at < now`。
- 状态机迁移到 `CANCELLED`，释放库存、释放券、写 Outbox。
- 用 `version` 乐观锁或条件更新，避免与支付回调并发。

### 5.5 退款

```text
申请退款 → 校验订单状态/金额/时限
  → 创建 refund(PROCESSING)
  → 调支付渠道退款
  → 回调/查询结果
  → 成功：refund=SUCCESS，订单=REFUNDED，释放/回滚积分
  → 失败：refund=FAILED，记录原因，可重试
```

退款必须幂等：同一订单同一金额不能重复退。

---

## 6. 知识点详解

### 6.1 SKU、快照与价格

- `dish` 是展示单元，`dish_sku` 是交易单元；价格挂在 SKU。
- 下单时把 `dish_name/sku_name/price` 复制到 `order_item`，叫**快照**。
- 历史订单永远读快照，不重新查当前菜单；否则商家改价会改历史订单。

金额：

```java
long amountCent = priceCent * qty;          // 禁止 double
BigDecimal yuan = BigDecimal.valueOf(amountCent, 2); // 仅展示
```

### 6.2 订单状态机

```text
CREATED → PENDING_PAYMENT → PAID → ACCEPTED → PREPARING
        → READY → PICKED_UP → DELIVERING → COMPLETED
   │           │
   └→ CANCELLED└→ REFUNDING → REFUNDED
```

实现方式：枚举 + 迁移表 + 条件更新。

```java
public enum OrderStatus {
  CREATED, PENDING_PAYMENT, PAID, ACCEPTED, PREPARING,
  READY, PICKED_UP, DELIVERING, COMPLETED,
  CANCELLED, REFUNDING, REFUNDED
}

public boolean canTransit(OrderStatus from, OrderStatus to) {
  return switch (from) {
    case PENDING_PAYMENT -> to == PAID || to == CANCELLED;
    case PAID -> to == ACCEPTED || to == REFUNDING;
    case ACCEPTED -> to == PREPARING;
    case PREPARING -> to == READY;
    case READY -> to == PICKED_UP;
    case PICKED_UP -> to == DELIVERING;
    case DELIVERING -> to == COMPLETED;
    default -> false;
  };
}
```

```sql
UPDATE orders
SET status = #{to}, version = version + 1
WHERE id = #{id} AND status = #{from} AND version = #{version}
```

返回 0 行 = 并发冲突/非法迁移，不要静默成功。

### 6.3 防超卖：三层防线

**第一层：Redis Lua 原子预扣**

```lua
-- KEYS[1] = stock:sku:{skuId}
-- ARGV[1] = qty
local stock = tonumber(redis.call('GET', KEYS[1]) or '-1')
if stock < tonumber(ARGV[1]) then
  return -1
end
redis.call('DECRBY', KEYS[1], ARGV[1])
return stock - tonumber(ARGV[1])
```

**第二层：DB 条件更新**

```sql
UPDATE stock
SET available = available - #{qty},
    reserved  = reserved + #{qty},
    version   = version + 1
WHERE sku_id = #{skuId} AND available >= #{qty}
```

**第三层：唯一索引 + 幂等**

- `orders(order_no)` 唯一。
- `idempotency_record(account_id, endpoint, idem_key)` 唯一。
- 支付回调 `provider_txn_id` 唯一。

**Redisson 锁的位置**：只用于“同一用户重复提交”“同一订单退款”这类短临界区。**不要**用一把 `lock:stock` 锁住所有 SKU，吞吐会崩；也不要把锁当作防超卖的唯一手段。

```java
RLock lock = redisson.getLock("lock:order:create:" + accountId);
if (!lock.tryLock(0, 3, TimeUnit.SECONDS)) {
  throw new BizException("BIZ_DUPLICATE_REQUEST");
}
try { return doCreate(cmd); } finally { lock.unlock(); }
```

锁的坑：lease 到期业务没执行完、Redis 主从切换丢锁、锁内做 RPC。解决：短临界区 + 幂等 + DB 条件更新兜底。

### 6.4 Redis 预扣与 DB 不一致怎么办

失败场景：

- Redis 扣了，DB 更新失败 → 立即补偿 `INCRBY`。
- DB 成功，Outbox 投递失败 → 轮询重试。
- Redis 重启丢数据 → 从 DB `available` 重建缓存。
- 进程崩溃在补偿前 → 定时对账（DB 为准），修复 Redis。

对账 SQL 思路：

```sql
SELECT sku_id, available FROM stock;
-- 与 Redis stock:sku:{id} 比较，差异写 reconciliation_log
```

面试话术：  
“我不追求 Redis 和 DB 强一致；Redis 是流量挡板，DB 是正确性边界，最终靠对账收敛。”

### 6.5 优惠券并发

- 领券：`user_coupon` 唯一索引 + 库存扣减（条件更新）。
- 用券：`UPDATE user_coupon SET status='LOCKED', order_id=? WHERE id=? AND status='UNUSED'`；返回 0 行说明被占用。
- 订单取消：条件更新回 `UNUSED`，并检查是否过期。
- 叠加规则：先满减、再券、再积分；顺序写死在价格计算器，输出明细。

### 6.6 Outbox + Redis Stream

**问题**：订单事务提交成功，但发 MQ 失败 → 下游不知道。

**方案**：业务表和 `outbox_event` 同一事务写入；后台轮询未发送事件，投递 Redis Stream；成功后标记 `SENT`。

```java
@Transactional
public void createOrder(...) {
  orderMapper.insert(order);
  outboxMapper.insert(OutboxEvent.orderCreated(order));
}
```

```java
@Scheduled(fixedDelay = 1000)
public void publish() {
  var events = outboxMapper.lockPending(100); // SELECT ... FOR UPDATE SKIP LOCKED
  for (var e : events) {
    redisStream.add("order-events", e.toMap());
    outboxMapper.markSent(e.id());
  }
}
```

消费端：

```java
// 读取 consumer group，处理成功 ACK；失败进 pending，重试后进死信
redis.opsForStream().createGroup("order-events", "fulfillment");
```

至少一次投递 + 消费幂等 = 实际不重复。

### 6.7 支付安全

- 验签：微信支付 APIv3 使用平台证书 + `Wechatpay-Signature`。
- 金额：以回调金额与订单 `pay_cent` 比对。
- 幂等：`provider_txn_id` 唯一；重复回调直接返回成功。
- 对账：每日拉渠道账单与 `payment` 比对。
- 密钥：放环境变量/密钥管理，绝不进 Git。

### 6.8 事务边界

- `@Transactional` 只包 DB 操作；不要在事务里调 LLM、支付、地图。
- 先锁库存/扣库存，再开事务？要保证补偿路径清晰。
- 长事务会占连接、放大锁等待；2C2G 下连接池很小（如 20），尤其致命。

---

## 7. 企业实践与常见坑

- 前端传的金额一律不信，后端重算。
- 订单商品必须快照，不能 join 当前菜单。
- 支付回调必须幂等 + 验签 + 金额校验。
- 取消订单与支付回调并发：用状态条件更新，只有一个成功。
- 优惠券“先用后锁”会超发；必须先锁券再创建订单。
- 库存缓存与 DB 双写不要在同一个大事务里做。
- 退款不要直接改订单状态，要有退款单。
- 定时任务多实例会重复执行：用 Redis 锁或 `SKIP LOCKED`。

---

## 8. 验收标准

- 100 并发抢 10 件库存：恰好 10 单成功，库存不为负。
- 同一 `Idempotency-Key` 连点 10 次：只有 1 个订单。
- 支付回调重放 10 次：只有 1 条支付成功，订单只迁移一次。
- 取消订单后库存/优惠券恢复，且不会二次释放。
- 预览金额与下单金额一致（同一时刻）。
- 非法状态迁移返回 409，不修改数据。
- 订单详情读的是快照，商家改价不影响历史订单。

## 9. 面试追问

1. Redis 扣了库存，DB 失败怎么办？进程崩了怎么办？
2. 为什么有了分布式锁还要 DB 条件更新？
3. 订单超时取消和支付回调同时发生，怎么保证只有一个生效？
4. Outbox 模式解决什么问题？消息重复消费怎么办？
5. 优惠券怎么防超发？先锁券还是先建订单？
6. 支付回调怎么防伪造、防重放？
7. 退款怎么保证不重复退？
8. 为什么金额用分不用 BigDecimal？
9. 订单状态机怎么设计？状态存在哪？
10. 2C2G 下连接池/事务要注意什么？
