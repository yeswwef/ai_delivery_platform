# 真香外卖 AI Native 平台 · 设计规划与知识书

> 版本：v1.0（2026-12）  
> 定位：简历级高级项目 / 2C2G 云服务器可部署 / GitHub 可演示  
> 目标：不是一个“堆功能”的外卖系统，而是一个能讲清楚架构取舍、并发安全、RAG 与 Agent 落地的 AI Native 平台。
>
> 单页阅读：[HTML 版](book.html) · [PDF 版](真香外卖-设计规划与知识书.pdf)（由 `build_book.py` 生成）

---

## 0. 先看全景

### 0.1 产品形态

保留 4 个逻辑端，但只部署 1 个后端：

| 端 | 使用者 | 形态 | 核心职责 |
|---|---|---|---|
| 用户端 | 顾客 | uni-app 小程序 + H5 | 首页超级入口、AI 点餐、拼单、下单、履约跟踪 |
| 商家端 | 门店/店长 | Vue 3 后台 | 菜单、订单、库存、经营 Copilot |
| 骑手端 | 配送员 | uni-app H5 | 接单、到店、取餐、送达、异常上报 |
| AgentOps | 运营/开发 | 商家端 `/ops` 路由 | Trace、评测、审批、Prompt/模型/工具管理 |

> “端”是产品边界，不是部署边界。2C2G 下坚持模块化单体；将来拆服务时，模块边界已经划好。

### 0.2 部署拓扑

```text
Internet
  │
Nginx（HTTPS / 静态资源 / SSE / 限流）
  ├── /            → 用户端 H5
  ├── /admin       → 商家端 + AgentOps
  ├── /rider       → 骑手端 H5
  └── /api         → Spring Boot 3.5 应用（模块化单体）
                        ├── MySQL 8      业务数据、Outbox、Agent 状态
                        ├── Redis 7      缓存、锁、Stream、GEO、限流
                        └── Qdrant       向量检索
```

### 0.3 技术栈

| 层 | 选型 | 说明 |
|---|---|---|
| 语言/框架 | Java 21 + Spring Boot 3.5 | 老系统从 2.7.3 升级；`javax → jakarta` |
| AI 框架 | Spring AI 1.1 | ChatClient、Tool Calling、RAG、MCP |
| Web | Spring MVC + Spring Security 6 | 单体应用，不引入 Gateway |
| ORM | MyBatis / MyBatis-Plus | 沿用现有项目 |
| 数据库 | MySQL 8 | 事务、条件更新、FULLTEXT ngram |
| 缓存/队列 | Redis 7 + Redisson | 缓存、分布式锁、Stream、GEO |
| 向量库 | Qdrant | 轻量、单容器、payload 过滤 |
| 文档解析 | Apache Tika | PDF/Word/HTML/Markdown |
| 前端 | Vue 3 + Vite + TS + Pinia + Element Plus | 商家端/AgentOps |
| 跨端 | uni-app + Vue 3 + TS | 用户端/骑手端 |
| 可观测 | Actuator + Micrometer + Grafana Cloud + Langfuse Cloud | 不本地部署重型观测栈 |
| 部署 | Docker Compose + Nginx + GitHub Actions + GHCR | 2C2G 只拉镜像，不构建 |
| 测试 | JUnit 5 + Testcontainers + Vitest + Playwright + k6 | 单元/集成/E2E/压测 |

### 0.4 明确不做的事

- 不做 Spring Cloud Gateway、Nacos、Sentinel 控制台：多一个 JVM，2C2G 吃不消。
- 不做 Kafka/RocketMQ：用 Redis Stream + Outbox，保留替换接口。
- 不做 Milvus/Elasticsearch：用 Qdrant + MySQL FULLTEXT 混合检索。
- 不做 4 个独立 Spring Boot 服务：模块化单体，按包边界隔离。
- 不做本地 LLM/embedding/rerank：全部走外部 API，服务器只做编排。
- 不自托管 Langfuse：用 Cloud 免费版，或落 `ai_trace` 表。

---

## 1. 模块地图

| 章节 | 模块 | 你会得到什么 |
|---|---|---|
| [00 学习地图](00-learning-map.md) | 功能→接口→知识点→练习的路线 | 知道先学什么、怎么练、怎么讲 |
| [01 工程底座与认证](01-foundation.md) | 架构、API 规范、异常、日志、JWT、RBAC、多端登录 | 企业级工程骨架与安全边界 |
| [02 商品与交易](02-trade.md) | 门店、菜品、库存、购物车、订单、支付、优惠券、防超卖 | 交易域完整链路与接口 |
| [03 履约与骑手](03-fulfillment.md) | 接单、派单、取餐、送达、GEO、WebSocket、ETA | 履约状态机与实时能力 |
| [04 AI 中台与 RAG](04-ai-platform.md) | 模型路由、SSE、Prompt、知识库、混合检索、评测 | RAG 从 0 到 1 |
| [05 Agent 与 AgentOps](05-agent.md) | Supervisor、工具、状态机、HITL、Trace、Eval | 可控、可观测的 Agent |
| [06 前端与部署](06-frontend.md) | 三端前端、设计系统、SSE/WS、Docker、CI/CD、2C2G | 能上线、能演示 |
| [07 路线图与面试](07-roadmap.md) | 12 周排期、里程碑、指标、面试题库 | 把项目讲成 40 分钟 |

---

## 2. 统一约定（所有模块遵守）

### 2.1 API 规范

- Base URL：`/api/v1`
- 认证：`Authorization: Bearer <access_token>`
- 成功响应：

```json
{ "code": 0, "message": "OK", "data": {}, "traceId": "..." }
```

- 业务错误：HTTP 4xx/5xx + `code` 业务码，例如 `ORDER_STOCK_NOT_ENOUGH`。
- 分页：请求 `page`（从 1 开始）、`size`；响应 `{ items, total, page, size }`。
- 幂等：创建订单/支付/退款必须带 `Idempotency-Key` 请求头。
- 金额：内部统一用 `long` 分（cents），展示层转元；禁止 `double`。
- 时间：ISO-8601，带时区；数据库存 UTC 或统一 `Asia/Shanghai`，项目内二选一并写死。
- 版本：URL 版本 `/v1`；破坏性变更升 `/v2`。
- 文档：springdoc-openapi 自动生成；接口必须写 `@Operation` 与示例。

### 2.2 错误码分段

| 段 | 含义 | 示例 |
|---|---|---|
| `0` | 成功 | — |
| `AUTH_*` | 认证/权限 | `AUTH_TOKEN_EXPIRED` |
| `PARAM_*` | 参数校验 | `PARAM_INVALID` |
| `BIZ_*` | 通用业务 | `BIZ_STATE_CONFLICT` |
| `ORDER_*` | 订单 | `ORDER_STOCK_NOT_ENOUGH` |
| `PAY_*` | 支付 | `PAY_SIGN_INVALID` |
| `AI_*` | AI 中台 | `AI_MODEL_TIMEOUT` |
| `AGENT_*` | Agent | `AGENT_TOOL_DENIED` |

### 2.3 代码分层

```text
controller  → 只做参数校验、鉴权、DTO 转换
application → 用例编排、事务边界、领域事件
domain      → 实体、值对象、领域服务、状态机
infrastructure → MyBatis、Redis、Qdrant、外部 API
```

规则：

- Controller 不写业务逻辑。
- 跨模块只调 `application` 接口，不直接调对方 Mapper。
- 领域层不依赖 Spring。
- 外部调用（LLM、支付、地图）必须有超时、重试、熔断、降级。

### 2.4 分支与提交

- 主干开发：`main` 始终可部署；功能分支 `feat/xxx`，生命周期 ≤ 3 天。
- Conventional Commits：`feat(order): support idempotent create`。
- PR 必须包含：变更说明、接口变更、测试结果、回滚方案。
- Code Review 清单：边界、幂等、事务、异常、日志、权限、性能、测试。
- 重要决策写 ADR（`docs/adr/0001-xxx.md`）：背景、选项、决定、后果。

### 2.5 Definition of Done

一个功能算完成，必须同时满足：

- 接口有 OpenAPI 文档与示例。
- 正常/异常/权限/幂等测试通过。
- 关键路径有日志与指标。
- 数据库变更通过 Flyway，可回滚。
- 前端有 loading/empty/error 三态。
- 更新 README/ADR。
- 不引入新的重型中间件（除非评审通过）。

---

## 3. 仓库结构

```text
sky-take-out/
  backend/
    sky-common/          # 通用返回、异常、工具、鉴权上下文
    sky-domain/          # 领域模型与状态机（可选拆分）
    sky-server/          # Spring Boot 启动模块（core + ai）
  web-merchant/          # Vue 3 商家端 + AgentOps
  web-user/              # uni-app 用户端
  web-rider/             # uni-app 骑手端
  deploy/
    docker-compose.yml
    nginx.conf
    .env.example
  docs/
    book/                # 本书
    adr/                 # 架构决策记录
    api/                 # OpenAPI 导出
  .github/workflows/
```

---

## 4. 怎么读这本书

- **只做后端**：01 → 02 → 03 → 04 → 05 → 06 的部署部分。
- **只做 AI**：01 的 API 约定 → 04 → 05 → 06 的 SSE 部分。
- **只做前端**：01 的认证/错误码 → 06 → 各接口章节的接口表。
- **准备面试**：每章末尾的“面试追问” + 07 的故事线。

每章固定结构：

1. 模块目标与边界
2. 功能清单
3. 接口清单（方法/路径/鉴权/幂等）
4. 数据模型
5. 核心链路
6. 知识点讲解 + 代码示例
7. 企业实践与常见坑
8. 验收标准与面试追问

---

## 5. 2C2G 资源红线

| 组件 | 预算 |
|---|---:|
| OS + Docker | 300MB |
| Nginx | 30MB |
| MySQL 8 | 400MB |
| Redis 7 | 100MB |
| Qdrant | 120MB |
| Spring Boot | 700MB |
| 合计 | ≈1.65GB |

- 必须加 2GB swap。
- 构建在 GitHub Actions，服务器只 `docker compose pull`。
- 任何新增服务先问：能否合并进现有进程？不能则放弃。
- 2C2G 是最低演示配置；2C4G 更稳。

---

## 6. 版本策略

- 本书以 **Boot 3.5 + Spring AI 1.1** 为主。
- Boot 4.2 + Spring AI 2.1 作为 v2 升级路线，不在 v1 引入。
- 所有版本在 `pom.xml` 的 `dependencyManagement` / BOM 锁定；升级必须过评测与回归。

---

## 7. 单页版与构建

- [HTML 单页版](book.html)：带侧边目录，适合浏览器阅读/搜索。
- [PDF 版](真香外卖-设计规划与知识书.pdf)：适合打印/分享。
- 重新生成：

```bash
python docs/book/build_book.py
# 再按需用 Chrome 打印 book.html 为 PDF
```

---

> 下一步：先看 [00 学习地图](00-learning-map.md) 规划顺序，再从 [01 工程底座与认证](01-foundation.md) 开始。
