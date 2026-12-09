# 03 · 商家履约、骑手与实时调度

> 交易域负责“下单并付钱”，履约域负责“这顿饭怎么送到用户手里”。这一章把商家接单、骑手接单、位置上报、派单、实时轨迹、ETA 串起来。

---

## 1. 模块目标与边界

```text
PAID → 商家接单 → 出餐 → 骑手取餐 → 配送 → 送达 → 完成
        │           │         │
        └→ 拒单/退款 └→ 异常   └→ 改派/超时
```

**边界**：

- 负责订单履约状态、配送任务、骑手在线状态与位置、派单、ETA、实时推送。
- 不负责支付/退款（交易域提供接口）。
- 不负责商家菜单维护（商品域）。
- 调度算法先规则化，不引入 OR-Tools/路径规划引擎。

---

## 2. 功能清单

### 2.1 商家端

- 新订单提醒（WebSocket/轮询兜底）。
- 接单、拒单（填原因→退款）、出餐完成。
- 订单列表/详情/今日统计。
- 门店营业状态、自动接单开关。
- 骑手到店提醒。

### 2.2 骑手端

- 登录/实名/健康证（演示可简化）。
- 上线/下线、接单开关。
- 任务大厅：附近待取餐任务。
- 接单、到店、取餐、送达。
- 位置上报、导航链接。
- 异常上报：商家出餐慢、联系不上用户、地址错误、餐损。
- 今日收入/完成单数。

### 2.3 调度与用户侧

- 派单：手动抢单 + 自动派单（规则分）。
- 改派、超时未接单重派。
- 用户端实时轨迹、骑手信息、预计送达。
- 送达确认、评价、售后入口。

---

## 3. 接口清单

### 3.1 商家

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/merchant/orders?status=&page=` | 订单列表 |
| POST | `/merchant/orders/{id}/accept` | 接单 |
| POST | `/merchant/orders/{id}/reject` | 拒单 `{reason}` |
| POST | `/merchant/orders/{id}/ready` | 出餐完成 |
| GET | `/merchant/stats/today` | 今日营业额/单量 |
| PATCH | `/merchant/store/status` | 营业/打烊 |
| PATCH | `/merchant/store/auto-accept` | 自动接单 |

### 3.2 骑手

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/rider/login` | 骑手登录 |
| PATCH | `/rider/status` | 上线/下线 `{online}` |
| GET | `/rider/tasks/available?lat=&lng=&radius=` | 附近待接任务 |
| POST | `/rider/tasks/{id}/accept` | 抢单 |
| POST | `/rider/tasks/{id}/arrive-store` | 到店 |
| POST | `/rider/tasks/{id}/pickup` | 取餐 |
| POST | `/rider/tasks/{id}/deliver` | 送达（可附照片） |
| POST | `/rider/tasks/{id}/exception` | 异常上报 |
| POST | `/rider/location` | 位置上报 `{lat,lng,accuracy,ts}` |
| GET | `/rider/stats/today` | 今日收入/单量 |

### 3.3 用户/实时

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/orders/{id}/tracking` | 骑手位置、ETA、轨迹 |
| GET | `/orders/{id}/events` | 履约事件时间线 |
| POST | `/orders/{id}/confirm` | 确认收货 |
| WS | `/ws/orders/{orderId}` | 订阅订单事件 |
| WS | `/ws/merchant` | 商家新单/催单 |
| WS | `/ws/rider` | 骑手派单/改派 |

### 3.4 内部

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/internal/dispatch/assign` | 触发派单（Outbox 消费者） |
| POST | `/internal/dispatch/reassign` | 改派 |
| GET | `/internal/eta?taskId=` | ETA 计算 |

---

## 4. 数据模型

```sql
delivery_task(
  id, order_id, store_id, rider_id, status,
  assign_type, dispatch_score, attempt_count,
  accepted_at, picked_up_at, delivered_at,
  version, created_at,
  UNIQUE(order_id)
)

rider(
  id, account_id, name, phone, status,
  online TINYINT, current_task_id,
  rating DECIMAL(3,2), completed_count,
  lat, lng, location_at
)

rider_location(
  id, rider_id, lat, lng, accuracy, speed,
  reported_at,
  KEY(rider_id, reported_at)
)

order_event(
  id, order_id, event_type, from_status, to_status,
  operator_type, operator_id, payload_json, created_at
)

dispatch_record(
  id, task_id, rider_id, score, distance_m,
  result, reason, created_at
)

eta_snapshot(
  id, task_id, prep_min, ride_min, buffer_min,
  eta_at, created_at
)
```

索引：

- `delivery_task(status, store_id)`、`delivery_task(rider_id, status)`。
- `rider(online, lat, lng)` 不建地理索引，位置放 Redis GEO。
- `order_event(order_id, created_at)`。

---

## 5. 核心链路

### 5.1 商家接单

```text
POST /merchant/orders/{id}/accept
  → 校验商家属于该门店、订单 PAID
  → 条件更新 orders SET status=ACCEPTED WHERE id=? AND status=PAID
  → 写 order_event
  → 创建 delivery_task(PENDING_ASSIGN)
  → Outbox(DeliveryTaskCreated) → 触发派单
  → WebSocket 通知用户“商家已接单”
```

拒绝：

```text
PAID → REFUNDING → CANCELLED/REFUNDED
```

拒单必须走退款 Saga，不能只改状态。

### 5.2 派单

**手动抢单**：骑手任务大厅用 Redis GEO 查附近待取任务，先到先得。

**自动派单**：

```text
候选骑手 = GEOSEARCH rider:online 半径 3km
过滤：在线、空闲、未超载、健康证有效
评分 = w1*距离 + w2*当前负载 + w3*评分 + w4*顺路度
取 topN，逐个发邀约（WebSocket），15 秒未接则下一个
```

评分示例：

```java
double score = 0.55 * normalizedDistance
             + 0.25 * activeTaskCount
             + 0.15 * (1 - rating / 5.0)
             + 0.05 * (1 -顺路度);
```

**并发抢单**：

```sql
UPDATE delivery_task
SET rider_id = #{riderId}, status = 'ACCEPTED', version = version + 1
WHERE id = #{taskId} AND status = 'PENDING_ASSIGN' AND rider_id IS NULL
```

返回 1 行才成功；0 行说明被抢走。

### 5.3 取餐与送达

```text
accepted → arrive-store → picked-up → delivering → delivered
```

每次迁移：

- 条件更新 `delivery_task.status` + `orders.status`（同一事务）。
- 写 `order_event` + Outbox。
- 推送 WS。
- 幂等：重复点击取餐返回“已取餐”，不重复写事件。

### 5.4 位置上报与轨迹

骑手端每 5–10 秒上报一次：

```text
POST /rider/location {lat,lng,accuracy,ts}
  → 校验骑手有进行中任务
  → Redis GEOADD rider:location lng lat riderId
  → Redis HSET rider:pos:{id} lat lng ts
  → 节流写 rider_location（每 30 秒或距离>50m）
  → 发布到 order 频道（WS）
```

**不要**每 1 秒写 MySQL；位置是高频时序数据，Redis 为主，MySQL 抽样归档。

### 5.5 实时推送

单机 WebSocket 简单；多实例要解决“用户连在 A，事件发生在 B”。

方案（按成本从低到高）：

1. 单实例部署：直接 `SimpMessagingTemplate` 推送（本项目 2C2G 先这样）。
2. 多实例：Redis Pub/Sub 广播，所有实例收到后只推给本机在线 session。
3. 更强：Redis Stream + 每个实例消费，按 userId 过滤。

```java
@Configuration
@EnableWebSocketMessageBroker
public class WsConfig implements WebSocketMessageBrokerConfigurer {
  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    registry.addEndpoint("/ws").setAllowedOriginPatterns("*").withSockJS();
  }
  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {
    registry.enableSimpleBroker("/topic", "/queue");
    registry.setApplicationDestinationPrefixes("/app");
  }
}
```

鉴权：握手时从 `token` 参数/Header 解析 JWT，放入 `Principal`；订阅 `/topic/order/{id}` 时校验订单归属，不能只靠前端隐藏。

### 5.6 ETA

```text
ETA = 当前时间
    + 商家剩余出餐时间
    + 骑手到店时间
    + 配送距离 / 平均速度
    + 缓冲（雨天/高峰/楼层）
```

简化实现：

```java
int prepMin = estimatePrep(order);          // 菜品数/历史均值
int toStoreMin = distance(rider, store) / 250;  // 250m/min
int toUserMin = distance(store, user) / 250;
int buffer = peakHour ? 8 : 4;
Instant eta = now.plus(prepMin + toStoreMin + toUserMin + buffer, MINUTES);
```

每次状态变化重算，写入 `eta_snapshot`；用户端展示“预计 18:42”，不要展示精确秒。

### 5.7 售后与异常

- 商家出餐慢：骑手上报 → 触发补偿券/退款评估。
- 联系不上用户：骑手上报 → 客服 HITL → 取消/二次配送。
- 餐损：拍照上传 → 售后单 → 退款/补发。
- 超时未送达：定时扫描 → 预警 → 补偿。

所有异常都写 `order_event`，客服/AI 可基于事件流处理。

---

## 6. 知识点详解

### 6.1 Redis GEO

```bash
GEOADD rider:online 121.4737 31.2304 rider:1
GEOSEARCH rider:online FROMLONLAT 121.47 31.23 BYRADIUS 3 km ASC COUNT 20
GEODIST rider:online rider:1 rider:2 km
```

- 底层是 geohash + zset，复杂度 O(log N)。
- 更新位置 = `GEOADD` 覆盖；不要先删后加。
- 骑手下线要 `ZREM`，否则会被派单。
- 精度：geohash 精度约 0.6m–几米，足够派单。

### 6.2 WebSocket vs SSE vs 轮询

| 方案 | 方向 | 适用 |
|---|---|---|
| WebSocket/STOMP | 双向 | 订单追踪、商家新单、骑手派单 |
| SSE | 服务端→客户端 | AI 流式回答、进度推送 |
| 轮询 | 客户端拉 | 兜底、低频状态 |

WebSocket 坑：

- 断线重连要重新订阅，前端要指数退避。
- 消息可能乱序/重复，事件带 `eventId`/`version`，前端按序应用。
- 多实例需要广播；单机 SimpleBroker 不支持集群。
- 连接数占内存，2C2G 要限制每用户连接数。

### 6.3 派单算法

先规则，后优化：

- 距离：GEOSEARCH 3km。
- 负载：当前进行中任务数 ≤ 3。
- 评分：距离 55%、负载 25%、评分 15%、顺路 5%。
- 邀约：先 top1，15 秒不接再 top2；避免广播给所有人造成抢单风暴。
- 改派：超时/拒单 → attempt_count++，超过 3 次转人工。

不要一上来做“全局最优路径规划”，数据量和算力都不支持；面试时说清楚“规则可解释、可回滚”。

### 6.4 状态机与幂等

履约状态迁移必须条件更新：

```sql
UPDATE delivery_task
SET status='PICKED_UP', picked_up_at=NOW(), version=version+1
WHERE id=? AND status='ACCEPTED' AND rider_id=?
```

重复请求返回当前状态，不报 500；写事件用 `event_id` 唯一索引防重。

### 6.5 事件驱动与顺序

- 同一订单的事件必须有序：用 `order_id` 作为 Redis Stream 的 key，或消费端按 `version` 排序。
- 跨订单可并行。
- 消费失败进 pending，重试上限后进死信，人工处理。
- 事件要携带 `occurredAt` 和 `version`，不要依赖消费时间。

### 6.6 位置数据的隐私与合规

- 只在实际配送期间采集，送达后停止。
- 用户端只展示脱敏轨迹（起点/终点/实时点），不展示骑手历史轨迹。
- 位置数据保留周期（如 30 天）后归档/删除。
- 生产环境用 HTTPS/WSS，禁止明文。

### 6.7 商家实时新单

- WebSocket 推送 + 声音提醒；断线时轮询 `/merchant/orders?status=PAID` 兜底。
- 自动接单：配置开关 + 规则（金额/距离/菜品），失败转人工。
- 新单提醒要幂等：同一订单只提醒一次，用 Redis `SETNX notify:order:{id}`。

---

## 7. 企业实践与常见坑

- 骑手“抢单”必须条件更新，不能先查再改。
- 骑手位置上报要限流，防恶意刷接口。
- 商家拒单不能只改状态，必须走退款。
- 用户确认收货前，订单不能直接 COMPLETED。
- WebSocket 断线后前端要拉一次全量状态，不能只等推送。
- 多实例部署时 SimpleBroker 不广播，必须 Redis Pub/Sub。
- ETA 不要用直线距离糊弄；至少用骑行距离系数 1.3–1.5。
- 轨迹点不要全量返回给用户，按时间抽稀。
- 定时任务多实例重复执行：Redis 锁 + 条件更新。

---

## 8. 验收标准

- 同一任务 20 个骑手并发抢：只有 1 人成功。
- 骑手重复点“取餐”：状态只迁移一次，事件不重复。
- 用户 WebSocket 断线重连：能拿到最新状态和轨迹。
- 商家 10 秒内收到新单提醒；断网恢复后补推。
- 派单 3km 内优先，超时自动改派。
- ETA 随状态变化更新，误差可解释。
- 位置上报 5 秒一次，MySQL 不被打爆。
- 异常上报生成售后事件，可被客服/AI 处理。

## 9. 面试追问

1. 骑手抢单怎么防并发？为什么不用分布式锁？
2. 多实例 WebSocket 怎么把消息推给正确用户？
3. 位置数据为什么放 Redis GEO 而不是 MySQL？
4. 派单评分怎么设计？怎么防止骑手挑单？
5. ETA 怎么算？天气/高峰怎么加缓冲？
6. 商家拒单后怎么退款？Saga 怎么补偿？
7. 订单事件乱序/重复怎么处理？
8. 2C2G 单机怎么支撑 WebSocket？
9. 骑手轨迹隐私怎么合规？
10. 自动派单失败怎么降级？
