# Step 1：M5 最小可交付 + 并发/幂等验收报告

> 日期：2026-12-14 20:10–21:20（Asia/Shanghai）
> 环境：Windows + Docker Desktop 29.7.2（compose v5.3.1）
> 结论：**Step 1 达成**。全栈 `docker compose up -d --build` 一键起 mysql / redis / qdrant / app / nginx，五容器 healthy；Actuator、CI、nginx 代理、订单幂等、优惠券互斥、团购库存并发全部通过。

---

## 1. 交付物

| 项 | 路径 / 说明 |
|---|---|
| 运行镜像 Dockerfile（轻量运行层） | `sky-take-out/Dockerfile.runtime`（`eclipse-temurin:17-jre` + curl + `dist/sky-server.jar` + HEALTHCHECK `/actuator/health`） |
| 多阶段构建 Dockerfile | `sky-take-out/Dockerfile`（CI 用：Maven 构建 + JRE 运行） |
| compose 全栈 | `deploy/docker-compose.yml`（mysql / redis / qdrant / app / nginx，健康检查 + 依赖顺序） |
| 初始化 SQL | `deploy/mysql/init/01-schema.sql`（结构）、`02-seed.sql`（业务数据 + 历史迁移记录）、`03-grants.sql`（Flyway 需读 performance_schema） |
| Actuator | `sky-server/pom.xml` 加 `spring-boot-starter-actuator`；`application.yml` 暴露 `health,info,metrics`（`show-details: never`） |
| 生产 profile | `sky-take-out/sky-server/src/main/resources/application-prod.yml`（全部环境变量注入） |
| nginx（容器内） | `deploy/nginx.conf`：`/`→商家端、`/platform/`→平台端、`/api/`→`/admin/`（改头）、`/user/` 与 `/api/user/`（SSE 关闭缓冲）→ `sky_server`、`/upload/`→静态、移除不存在的 `/ws/` |
| nginx（本机 1.20.2） | `fly_takeout/nginx-1.20.2/conf/nginx.conf` 同步：upload 与 api 代理指向运行中的服务，清理失效的 `webservers` 上游并修正过期的 Java 路径 |
| CI | `.github/workflows/ci.yml`（Java 17 + Maven cache，`mvn -pl sky-server -am -DskipTests package`） |
| 并发/幂等实现 | 新增 `IdempotencyMapper` + `IdempotencyService`；`OrderController#submit` 支持可选请求头 `Idempotency-Key`（不带头保持原逻辑） |

## 2. Docker 栈验收

- 启动：`deploy/` 下 `docker compose up -d --build app`，约 1 分钟完成（改用本地打包 jar + 轻量镜像；容器内 Maven 构建因重新下载依赖单次需 10–14 分钟，已弃用为默认路径）。
- 状态：mysql、redis、qdrant、app、nginx 均 `healthy` / `running`。
- 健康：
  - `docker exec zhenxiang-app-1 curl -fsS http://127.0.0.1:8080/actuator/health` → `{"status":"UP"}`
  - `/actuator/info` → `{}`；`/actuator/metrics` 可访问
  - `http://127.0.0.1/` → 200（商家端）；`http://127.0.0.1/platform/` → 200（平台端）
  - 登录：`POST /api/employee/login`（admin / **已轮换口令**）→ code=1 token；`POST /user/user/login/password`（demo / 123456）→ code=1 token
- 关键排障（均为真实踩坑，已写入 commit/报告）：
  1. 应用镜像内 Redis 连 `localhost`：Spring Boot 3 用 `spring.data.redis.*`（不是 `spring.redis.*`），已改 `application.yml` 用 `${sky.redis.host/port/database}`，prod profile 用环境变量覆盖。旧镜像早于修改，重建后恢复。
  2. Flyway 11 启动失败：`SELECT command denied to user 'sky'@'%' for table 'user_variables_by_thread'`，已 `GRANT SELECT ON performance_schema.* TO 'sky'@'%'` 并写入 `deploy/mysql/init/03-grants.sql`。
  3. 旧数据缺少 V43/V44 列：初始化库使用 `mysqldump` 当前结构（已含 V43/V44），Flyway 历史记录同步 dump，无缺失。
  4. 容器内 Maven 构建耗时：改为本地 `mvn package` 后 `dist/sky-server.jar` + `Dockerfile.runtime`，并删除了旧 `target` 构建上下文干扰（`.dockerignore`）。

## 3. 并发与幂等验收（2026-12-14 21:08–21:12）

所有用例均在 compose 栈上执行；订单创建通过 nginx 80 端口访问（`POST /user/order/submit`），使用 demo 用户 JWT。

### 3.1 订单提交幂等（同一 Idempotency-Key，10 并发）

- 请求：`POST /user/order/submit`，`Authorization: <token>`，`Idempotency-Key: idem-test-20261214-2110`，body `{ "addressBookId": 2, "payMethod": 1, "storeId": 2 }`，并发 10 个线程。
- 结果：
  - 10 个响应全部成功（code=1），`data.id` 全部为 **107**（distinct=1）。
  - `orders` 行数 89 → 90（**+1**）；`idempotency_record` 新增 **1** 行（idem_key 为 64 位 SHA-256）。
  - 结论：同 key 并发只落 1 单；`IdempotencyService` 中对在途请求的等待（15×200ms）与失败删除记录逻辑有效。

### 3.2 优惠券并发占用与复用（user_coupon id=4，store 2）

- 并发 2 个不同 Idempotency-Key + 同一个 `userCouponId=4`：
  - #0 成功（订单 **108**）；#1 返回 `code=0`，`msg=优惠券已被占用，请重新选择`。
  - 新增订单 1 条；`user_coupon` id=4 `status=USED`、`order_id=108`。
- 顺序重放（重新加购后再次提交同一券）→ `code=0`，`msg=优惠券已使用或已失效`。
- 结论：`CouponServiceImpl.lock` 的原子 UPDATE 加锁生效，未出现双花。

### 3.3 团购库存并发（setmealId=40，store 1，临时 stock=3，10 并发）

- 结果：成功 **3**（订单 id=109/110/111），失败 7（`msg=团购库存不足`）。
- 账实一致：DB `stock=0`、`sold=11`（测试前 sold=8）；Redis `group:stock:40` = 0；无超卖。
- 收尾：恢复 DB `stock=92 / sold=8`，删除 Redis key，恢复演示数据。
- 过程中修复的真实缺陷：
  - 团购订单插入 `orders` 时缺 `store_id`（`Column 'store_id' cannot be null`）→ `GroupSetmealVO` 增加 `storeId`，`GroupSetmealMapper.xml` 查询补 `s.store_id`，`GroupServiceImpl.createOrder` 写入 `storeId`（缺省 1）。
  - 缺 `discount_amount`（`cannot be null`）→ builder 补 `totalAmount(amount)`、`discountAmount(BigDecimal.ZERO)`。
  - 修复前并发请求返回 500；修复后 3 成功 7 库存不足，账实一致。

## 4. 遗留（Step 1 范围内已关闭，后续步骤继续）

- `orders.number` 为 `System.currentTimeMillis()`，无唯一索引；并发极少量同毫秒有极小概率冲突，业务下单已由幂等键保护，后续可加唯一索引（非 Step 1 阻断）。
- `idempotency_record` 无定期清理；后续可加定时清理或 24h 过期。
- `application.yml` 中微信/阿里云占位与 dev 数据库口令仍属本地凭证，需上线前外置（Step 1 未改，属安全边界，记录在 G8）。
- 单测、压测、Outbox 仍缺（G10 部分关闭：CI 与 Actuator 已补，压测/单测在 Step 5）。
- 演示视频与 Step 2 演示链路未做。

## 5. 复现脚本

- 本地脚本：`docs/reports/scripts/concurrency_acceptance.py`（从 `logs` 中整理出的可重复执行版本，占位符需替换为实际 token/密码）。
- 评测与构建命令见 `docs/reports/后续工作步骤说明书.md` 附录 A。

---

## 6. 附：本次构建/启动命令

```powershell
# 本地打包（约 30 秒，本地 .m2 缓存）
cd D:\ai_delivery_platform\sky-take-out
D:\maven\apache-maven-3.9.4-bin\apache-maven-3.9.4\bin\mvn.cmd -q -DskipTests -pl sky-server -am package
Copy-Item sky-server\target\sky-server-1.0-SNAPSHOT.jar ..\deploy\dist\sky-server.jar -Force

# Docker 栈
cd D:\ai_delivery_platform\deploy
docker compose up -d --build app
docker compose ps
```
