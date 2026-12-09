# 07 · 路线图、演示与面试手册

> 这份文档解决三个问题：**怎么在 12–14 周内做完、怎么讲清楚、面试怎么答**。

---

## 1. 总目标

在 2 核 2G 单机、单人开发的前提下，交付一个可运行、可演示、可讲深的“AI-native 外卖平台”：

- 4 个端：用户、商家、骑手、AgentOps。
- 1 个后端：模块化单体，Spring Boot 3.5 + Spring AI 1.1。
- 1 条 AI 主线：RAG + 工具调用 + 受控 Agent + 评测。
- 1 套工程规范：CI、测试、可观测、部署、文档。

**不追求**：高并发大促、真实支付上线、跨城调度、平台运营端。

---

## 2. 12 周路线图

| 周 | 主题 | 交付物 | 验收 |
|---|---|---|---|
| 0 | 准备 | 仓库/分支规范、Docker Compose、CI 骨架、数据库迁移 | 本地一键起 MySQL/Redis/Qdrant/后端 |
| 1–2 | 工程底座 | 登录/JWT/刷新、RBAC、统一响应/异常、traceId、幂等组件 | 登录→鉴权→接口全链路；单测 ≥60% |
| 2–3 | 交易域 | 菜单/购物车/订单/库存/优惠券；Redis Lua + DB 条件更新 | 并发不超卖、重复下单只 1 单 |
| 3–4 | 支付与履约 | 模拟支付/回调、超时取消、商家接单、骑手任务状态机 | 支付回调重放只 1 次；状态非法迁移 409 |
| 4–5 | 实时与地图 | Redis GEO、派单、位置上报、WebSocket/轮询兜底 | 20 骑手抢 1 单只 1 人成功；断线可恢复 |
| 5–6 | AI 底座 | 模型网关、SSE、Prompt、会话、Trace | 流式首 token <2s；停止生成可用 |
| 6–7 | RAG | 文档解析/分块/embedding、Qdrant、MySQL 全文、RRF、引用 | 50 条评测 Recall/Faithfulness 达标 |
| 7–8 | Agent | 工具注册、状态机、导购/下单草稿、HITL 审批 | 下单只生成草稿；退款超阈值必审批 |
| 8–9 | 商家 Copilot | 经营简报、菜单工程、评价洞察、活动建议 | 报表与订单数据一致；只读建议 |
| 9–10 | AgentOps | Run/Trace、审批队列、评测、成本看板 | 可回放每一步；评测可回归 |
| 10–11 | 前端完善 | 用户 H5/小程序、商家端、骑手端、设计系统 | 三端主流程可用；移动端适配 |
| 11–12 | 部署与压测 | Docker/Nginx/HTTPS、CI/CD、2C2G 压测、故障演练 | 24h 稳定；P95 达标；可回滚 |
| 12–13 | 演示与面试 | Demo 脚本、录屏、简历、问答手册 | 8 分钟讲完；每个取舍能解释 |
| 13–14 | 缓冲 | 修 bug、补文档、可选 v2 实验 | 不延期核心功能 |

> 如果只有 8 周：砍商家 Copilot、骑手自动派单、AgentOps 高级看板；保留交易 + RAG + 单 Agent + 三端。

---

## 3. 里程碑

### M1 可登录、可下单（第 4 周）

- 商家能登录、看订单、接单。
- 用户能点餐、下单、模拟支付。
- 库存不超卖、重复下单幂等。

### M2 可履约（第 6 周）

- 骑手抢单/取餐/送达。
- 用户能看到骑手位置/ETA。
- 商家出餐、拒单退款闭环。

### M3 可对话（第 8 周）

- AI 管家能导购、解释订单、引用知识。
- RAG 评测达标，Trace 可查。

### M4 可执行（第 10 周）

- Agent 能生成下单草稿、售后方案。
- 写操作有审批、有审计、可回放。

### M5 可交付（第 12 周）

- 2C2G 部署、CI/CD、监控、演示视频。
- 文档/README/接口文档齐全。

---

## 4. 演示脚本（8 分钟）

1. **开场（30s）**：一句话——把外卖平台做成 AI-native，点餐只是入口。
2. **用户端（2min）**：首页 AI 场景 → 对 AI 说“3 人 100 元不吃辣有小孩” → 生成套餐 → 确认下单 → 看骑手轨迹/ETA。
3. **商家端（1.5min）**：新单提醒 → 接单 → 出餐 → 看今日经营简报 → AI 建议下架低毛利菜。
4. **骑手端（1min）**：上线 → 附近任务 → 抢单 → 取餐 → 送达（模拟定位）。
5. **AgentOps（2min）**：打开一次 Run Trace → 展示工具调用/审批 → 展示 RAG 引用与评测报告。
6. **架构与取舍（1min）**：4 端 1 后端、Redis Stream 替 Kafka、Qdrant 替 Milvus、状态机替 LangGraph、2C2G 预算。
7. **收尾（30s）**：指标（不超卖/幂等/评测分数）+ 下一步。

演示前检查：

- 数据预热（菜单、订单、知识库）。
- 断网/模型超时降级预案。
- 录屏备份，防现场网络问题。

---

## 5. 简历写法

### 5.1 中文

> **真香外卖 · AI-native 外卖平台（个人项目）**  
> Java 21 / Spring Boot 3.5 / Spring AI 1.1 / MySQL / Redis / Qdrant / Vue 3 / uni-app  
> - 设计 4 端 1 后端架构（用户/商家/骑手/AgentOps），模块化单体部署于 2C2G，支撑点餐、履约、经营分析全链路。  
> - 交易域用 Redis Lua 预扣 + DB 条件更新 + 幂等键防超卖/重复下单，100 并发抢 10 库存零超卖。  
> - 基于 Outbox + Redis Stream 实现订单事件最终一致，替代 Kafka；支付回调验签 + 唯一键幂等。  
> - 搭建 RAG（混合检索 + RRF + 重排 + 引用）与受控 Agent（工具白名单/状态机/HITL 审批），50 条评测集 Faithfulness ≥0.9。  
> - 落地 AgentOps：Trace 回放、评测门禁、Token/成本看板；CI/CD + Docker 单机部署。

### 5.2 英文（可选）

> Built an AI-native food delivery platform with 4 clients and a modular monolith (Java 21, Spring Boot 3.5, Spring AI). Implemented oversell-safe ordering (Redis Lua + DB conditional updates + idempotency), Outbox/Redis Stream eventing, hybrid RAG with citations, and a guarded tool-calling agent with human approval. Deployed on a 2C2G VPS with CI/CD and AgentOps tracing/eval.

**不要写**：精通、高并发百万级、支撑千万用户。写可验证的数字。

---

## 6. 面试问答

### 6.1 架构

**问：为什么 4 个端只做 1 个后端？**  
答：4 个 JVM 在 2C2G 上内存不够；按模块化单体拆分包边界，后续可按流量拆服务。端是交互边界，不是部署边界。

**问：为什么不用微服务/Spring Cloud？**  
答：当前团队 1 人、流量小、机器小；Nacos/Gateway/Sentinel 控制台本身就要 1G+。用 Nginx + Resilience4j + 模块边界替代，保留拆分路径。

**问：为什么 Redis Stream 不用 Kafka？**  
答：Kafka 常驻 1G+，2C2G 放不下；Redis Stream 支持消费组/ACK/pending，配合 Outbox 满足最终一致。若流量增长可换 Kafka，生产/消费接口不变。

### 6.2 交易

**问：怎么防超卖？**  
答：三层——Redis Lua 原子预扣挡流量；DB `UPDATE ... WHERE available>=?` 保证正确性；唯一索引/幂等键防重复。失败补偿 + 定时对账收敛。

**问：Redis 扣了 DB 失败怎么办？**  
答：立即 `INCRBY` 补偿；进程崩溃靠对账任务以 DB 为准修复；不追求强一致，追求最终一致。

**问：重复下单怎么防？**  
答：前端按钮防抖 + 后端 `Idempotency-Key` 唯一索引 + 订单号唯一；重复请求返回同一订单。

**问：支付回调怎么防重放？**  
答：验签 + 金额校验 + `provider_txn_id` 唯一 + 状态条件更新；重复回调直接返回成功。

### 6.3 AI/RAG

**问：为什么混合检索？**  
答：dense 语义召回，BM25 精确匹配菜名/编号；RRF 融合无需调权重，工程稳。

**问：怎么评估 RAG？**  
答：黄金集 + Context Recall/Precision、Faithfulness、Answer Relevancy、引用准确率；CI 门禁，人工抽检。

**问：怎么防 Prompt 注入？**  
答：资料与指令分离、工具白名单、参数校验、输出过滤、越权检索过滤 `store_id`；系统提示不泄露。

### 6.4 Agent

**问：为什么不用 LangGraph？**  
答：MVP 场景是“工具循环 + 审批”，状态机足够；不引入 Python 运行时，2C2G 更稳；状态存 MySQL 可恢复。复杂图编排作为 v2。

**问：Agent 怎么防越权？**  
答：工具级 RBAC + 数据域 + 参数不接受模型传 accountId + 写操作审批 + 全量审计。

**问：多智能体怎么防互相甩锅？**  
答：Supervisor 有向路由、最大步数、共享结构化上下文、子 Agent 工具白名单；失败转人工，不无限重试。

### 6.5 工程

**问：2C2G 怎么分配内存？**  
答：OS 300M、Nginx 30M、MySQL 400M、Redis 100M、Qdrant 120M、App 700M，加 2G swap；JVM 限 640M，连接池 10–20。

**问：怎么保证上线可回滚？**  
答：镜像固定版本、CI 构建、部署前健康检查、数据库迁移向后兼容、保留上一版镜像；失败自动回滚。

**问：项目中最大的难点？**  
答：不是某个框架，而是“在资源约束下做取舍”——4 端 1 后端、Stream 替 Kafka、Qdrant 替 Milvus、状态机替 LangGraph；每个取舍都有数据/容量依据。

---

## 7. 风险与应对

| 风险 | 影响 | 应对 |
|---|---|---|
| 2C2G OOM | 服务挂 | 内存限额、swap、压测、日志轮转 |
| 模型 API 超时/涨价 | AI 不可用 | 网关超时/熔断/备用模型/规则降级 |
| RAG 效果差 | 演示翻车 | 先评测再调 Prompt；准备无答案兜底 |
| 范围蔓延 | 延期 | 砍非核心端/功能；M1–M5 里程碑 |
| 支付无法真实接入 | 无法演示 | 模拟支付 + 回调签名；真微信作为可选 |
| 地图 Key 限额 | 定位不可用 | 静态示意图降级；缓存 |
| 单人开发 | 质量风险 | 自动化测试 + CI + 代码评审（可请同学） |

---

## 8. 工程协作规范

### 8.1 分支

```text
main        保护分支，可部署
develop     集成分支
feat/*      功能
fix/*       修复
chore/*     构建/文档
```

### 8.2 提交

```text
feat(order): support idempotent order creation
fix(stock): release redis stock on db conflict
docs(book): add fulfillment chapter
```

### 8.3 PR 检查

- 编译/单测/前端 build 通过。
- 新增接口有鉴权/参数校验/错误码。
- 涉及金额/库存/状态机有测试。
- 数据库变更含迁移脚本/回滚说明。
- AI 变更附评测结果。

### 8.4 DoD（完成定义）

- 代码 + 单测 + 接口文档。
- 本地/CI 通过。
- 日志/traceId 可排查。
- 无硬编码密钥。
- 更新 README/变更记录。

---

## 9. 指标看板

| 类别 | 指标 | 目标 |
|---|---|---|
| 交易 | 超卖数 | 0 |
| 交易 | 重复订单 | 0 |
| 支付 | 回调重复处理 | 0 |
| 履约 | 抢单冲突成功数 | 1 |
| AI | 首 token P95 | <2s |
| AI | RAG Faithfulness | ≥0.9 |
| Agent | 工具选择准确率 | ≥0.85 |
| Agent | 越权调用 | 0 |
| 系统 | 2C2G 24h 可用 | ≥99% |
| 系统 | P95 API | <500ms（非 AI） |

---

## 10. 未来 6 个月（v2）

- Boot 4.2 + Spring AI 2.1 升级，MCP 2026 规范。
- LangGraph 作为复杂编排实验（Python 侧车）。
- 多租户/平台运营端（若真要做商业化）。
- 真实微信支付/地图/短信。
- 预测：销量/备货/ETA（XGBoost/LightGBM）。
- 语音点单（Whisper + TTS）。
- 多智能体协作 + A2A 跨系统。
- 可观测：OpenTelemetry + Langfuse 自建。

---

## 11. 最后的话

这个项目的价值不在“用了多少新框架”，而在：

1. 你能把**业务链路**讲完整（下单→支付→履约→售后）。
2. 你能把**取舍**讲清楚（为什么不用 Kafka/Milvus/LangGraph）。
3. 你能把**AI 做得可控**（RAG 评测、工具权限、HITL、Trace）。

把这三件事讲透，比堆十个技术名词更有说服力。
