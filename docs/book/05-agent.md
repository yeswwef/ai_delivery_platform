# 05 · Agent：工具调用、状态机、多智能体与 AgentOps

> Agent 不是“让大模型随便调用接口”，而是“有边界、有状态、可审批、可回放”的业务自动化。本章把 AI 管家、商家 Copilot、售后 Agent 落到可实现的工程结构。

---

## 1. 模块目标与边界

```text
用户目标 → 意图识别 → 计划 → 工具调用 → 观察结果
        → 继续/结束 → 审批（写操作）→ 执行 → 回复/引用
```

**边界**：

- 负责 Agent 编排、工具注册、状态、审批、回放、评测。
- 工具本身属于各业务域（订单/库存/售后），Agent 只调用。
- 不在 Agent 内直接写 SQL；所有写操作走领域 Service。
- MVP 不引入 LangGraph/独立 Agent 运行时；用状态机 + Spring AI Tool Calling + MCP。

---

## 2. 功能清单

### 2.1 用户 AI 管家

- 多轮对话、偏好记忆（不吃辣/预算/人数）。
- 导购：按预算/口味/人数推荐菜品。
- 拼单：收集多人偏好、生成分栏方案。
- 下单草稿：生成购物车/订单预览，用户确认后调用交易接口。
- 订单查询、进度解释、售后引导。
- 转人工（HITL）。

### 2.2 商家 Copilot

- 今日经营简报：营业额/单量/差评/退款。
- 菜单工程：毛利/销量四象限，建议下架/提价。
- 评价洞察：差评主题聚类、回复草稿。
- 活动建议：满减/券力度模拟（只读建议，不直接改价）。
- 预约排班/备货建议（规则+预测）。

### 2.3 售后 Agent

- 识别问题：迟到/少餐/口味/餐损。
- 查订单、查政策、查赔付规则。
- 生成处理方案（退款/补券/补送）。
- 小额自动执行；大额/异常转人工审批。
- 全程留痕、可回放。

### 2.4 骑手助手

- 任务查询、路线/地址解释、异常上报引导。
- 规则问答（超时/罚款/申诉）。
- 不做自动接单/改派（安全边界）。

### 2.5 AgentOps

- Agent 配置、工具白名单、模型路由。
- Run 列表/Trace/步骤回放。
- 审批队列、失败重试、死信。
- 评测集、回归、成本/延迟看板。

---

## 3. 接口清单

### 3.1 对话与任务

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/agent/chat` | 同步 Agent 对话 |
| POST | `/agent/chat/stream` | 流式（SSE） |
| GET | `/agent/runs/{id}` | Run 详情/步骤 |
| POST | `/agent/runs/{id}/cancel` | 取消 |
| POST | `/agent/approvals/{id}/approve` | 审批通过 |
| POST | `/agent/approvals/{id}/reject` | 驳回 |
| GET | `/agent/approvals?status=` | 待审批列表 |
| GET | `/agent/tools` | 当前用户可用工具 |
| POST | `/agent/feedback` | 反馈 |

### 3.2 管理

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/admin/agent/configs` | Agent 配置 |
| PUT | `/admin/agent/configs/{code}` | 更新 Prompt/模型/工具 |
| GET | `/admin/agent/runs?status=` | Run 列表 |
| GET | `/admin/agent/evals` | 评测集 |
| POST | `/admin/agent/evals/run` | 跑评测 |
| GET | `/admin/agent/usage` | Token/费用/成功率 |

### 3.3 MCP

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/mcp/tools` | 工具清单（内部） |
| POST | `/mcp/invoke` | 统一调用（带签名/鉴权） |

---

## 4. 数据模型

```sql
agent_config(
  id, code, name, model, system_prompt, prompt_version,
  max_steps, timeout_ms, status, created_at
)

agent_run(
  id, run_no, agent_code, account_id, scene,
  goal, status, step_count, token_in, token_out,
  cost_cent, started_at, finished_at, error,
  KEY(account_id, started_at)
)

agent_step(
  id, run_id, step_no, type, thought_summary,
  tool_name, tool_input_json, tool_output_json,
  status, latency_ms, created_at
)

tool_call(
  id, run_id, step_id, tool_name, idempotency_key,
  input_json, output_json, status, error, created_at,
  UNIQUE(run_id, step_no)
)

approval(
  id, run_id, step_id, type, risk_level,
  payload_json, status, approver_id, comment,
  created_at, decided_at
)

agent_memory(
  id, account_id, memory_type, key, value_json,
  expire_at, created_at,
  UNIQUE(account_id, memory_type, key)
)
```

---

## 5. 核心链路

### 5.1 一次 Agent Run

```text
1. 鉴权/限流 → 加载 agent_config、用户记忆
2. 组装系统提示 + 工具列表 + 最近对话
3. 模型决策：
   a. 直接回答 → 结束
   b. 调工具 → 校验工具/参数/权限
4. 执行工具（超时/重试/幂等）
5. 把结果作为 observation 回填，继续下一轮
6. 达到 max_steps/超时/需要审批 → 停
7. 保存 run/step/trace，返回答案或审批卡片
```

**硬限制**：

- `max_steps = 8`，防止无限循环。
- 单工具超时 5s，整 Run 60s。
- 同一工具同一参数连续失败 2 次 → 停止并解释。
- 写操作必须审批或白名单。

### 5.2 工具契约

每个工具必须有：

```java
public record CreateOrderDraftTool(
    @ToolParam String storeId,
    @ToolParam List<Item> items,
    @ToolParam(required = false) String couponId
) {}

@Tool(description = "根据菜品和数量生成订单草稿，不扣库存、不支付")
public OrderDraft createOrderDraft(CreateOrderDraftTool req) { ... }
```

要求：

- 描述明确“做什么/不做什么/返回什么”。
- 参数用 schema 校验（必填/范围/枚举）。
- 工具内部做权限校验，不信任模型传的 accountId。
- 写工具带 `idempotencyKey`，重复调用不重复执行。
- 返回结构化结果 + 人类可读摘要。

### 5.3 状态机（替代 LangGraph）

```text
INIT → THINKING → TOOL_CALL → OBSERVE → THINKING
                                  │
                                  ├→ WAITING_APPROVAL → EXECUTING → DONE
                                  └→ FAILED / CANCELLED
```

```java
public enum RunState { INIT, THINKING, TOOL_CALL, OBSERVE,
  WAITING_APPROVAL, EXECUTING, DONE, FAILED, CANCELLED }
```

为什么自研：

- 2C2G 不再加 Python 运行时。
- 状态持久化在 MySQL，重启可恢复。
- 审批/权限/审计是业务强需求，框架未必贴合。
- 逻辑清晰，面试能讲透。

LangGraph 适合复杂分支/图编排；本项目 MVP 用状态机 + 工具循环足够。

### 5.4 写操作与 HITL

风险分级：

| 级别 | 例子 | 处理 |
|---|---|---|
| L0 只读 | 查菜单/订单/报表 | 自动执行 |
| L1 低风险写 | 加购物车、领券、生成草稿 | 自动 + 可撤销 |
| L2 中风险 | 下单、取消、补券 | 用户确认 |
| L3 高风险 | 退款、改价、赔付、改派 | 人工审批 + 二次确认 |

审批流：

```text
Agent 生成 proposal → 创建 approval(WAITING)
  → 前端展示“将退款 ¥18，原因：迟到 20 分钟”
  → 用户/客服通过 → 执行工具 → 回填结果
  → 超时 10 分钟自动驳回
```

审批必须记录：谁、何时、看了什么、改了什么。

### 5.5 Supervisor 多智能体

```text
Supervisor（路由/汇总）
  ├─ ConsultAgent（导购/营养/搭配）
  ├─ OrderAgent（下单/查询/取消）
  ├─ AfterSalesAgent（售后/赔付）
  └─ MerchantAgent（经营分析）
```

规则：

- Supervisor 只做路由和汇总，不直接调业务写工具。
- 子 Agent 有独立 Prompt/工具白名单/最大步数。
- 交接用结构化 `Handoff{agent, reason, context}`，不要自由文本“你去找 X”。
- 共享状态用 `AgentContext`（用户/门店/订单/预算/偏好），不靠多轮聊天传递。
- 子 Agent 失败 → Supervisor 降级/转人工，不无限重试。

MVP 先单 Agent + 工具；当工具有 15+ 且场景差异大时再拆 Supervisor。

### 5.6 记忆

- 短期：当前会话最近 6–10 轮，超长摘要。
- 长期：`agent_memory` 存偏好（不吃辣/预算/地址），带 TTL。
- 事实：订单/价格从工具查，不靠记忆。
- 隐私：手机号/地址脱敏；用户可删除记忆。
- 记忆写入要确认（“记住我不吃辣”），避免模型乱记。

### 5.7 MCP

- MCP Server 暴露工具/资源/Prompt；Agent 作为 Client。
- 传输：STDIO（本地）/Streamable HTTP（远程）。
- 安全：工具白名单、调用方鉴权、参数校验、审计。
- 不要把数据库直连暴露成 MCP 工具；只暴露领域能力。
- 工具版本化，破坏性变更升版本。

### 5.8 AgentOps

Trace 树：

```text
run
 ├─ llm.call (prompt, tokens, latency)
 ├─ tool.call (name, args, result, latency)
 ├─ retrieval (query, topK, scores)
 └─ approval (risk, decision)
```

指标：

- 任务成功率、平均步数、工具错误率。
- P95 延迟、token/单均成本。
- 审批通过率、人工介入率。
- 评测集通过率、回归 diff。

评测：

- 工具选择是否正确（该调 A 却调 B）。
- 参数是否正确（漏了 storeId）。
- 是否越权（普通用户调用退款）。
- 多轮是否丢失上下文。
- 失败是否优雅降级。

---

## 6. 知识点详解

### 6.1 Agent 与 Workflow/RAG 的区别

- RAG：检索增强回答，一步或两步。
- Workflow：固定步骤，可预测。
- Agent：模型决定下一步调什么工具，适合开放目标。
- 企业里 80% 场景用 Workflow + 少量 Agent；不要为了“Agent”而 Agent。

### 6.2 Tool Calling 原理

模型输出结构化 `tool_calls`（name + arguments），应用执行后把结果作为 `tool` 消息回填，模型继续。关键在应用侧：

- 工具注册表（name → schema + executor）。
- JSON Schema 校验。
- 超时/重试/幂等。
- 权限与审计。
- 结果截断（大结果不要全塞回模型）。

### 6.3 ReAct 与 Plan-Execute

- ReAct：Thought → Action → Observation 循环，简单灵活，易绕圈。
- Plan-Execute：先出计划再执行，适合多步任务，计划可能过时。
- 本项目：工具循环 + 最大步数 + 失败即停；复杂任务先给计划再执行。

### 6.4 防绕圈

- 最大步数/最大 token/最大时长。
- 相同工具+参数哈希去重。
- 连续无进展检测（observation 无新信息）。
- 失败两次换策略或转人工。
- 系统提示明确“信息足够就回答，不要反复查”。

### 6.5 工具权限

- 工具级 RBAC：`order:read`、`refund:write`。
- 数据域：商家只能查本店，用户只能查自己。
- 参数注入：accountId 从登录态取，不接受模型传。
- 写工具二次校验：状态机 + 金额上限 + 频控。

### 6.6 多智能体的代价

- 调用次数/token 翻倍，延迟上升。
- 责任边界模糊，出错难定位。
- 上下文传递易丢。
- 只有在场景差异大、工具多、团队可分工时才拆；否则单 Agent + 工具足够。

### 6.7 审批设计

- 审批是业务状态，不是弹窗。
- 审批卡片要展示“依据/金额/影响”。
- 审批人要有权限；不能自己批自己（高风险）。
- 超时/驳回要回滚已预占资源。
- 全链路审计，支持追责。

### 6.8 失败与补偿

- 工具失败：重试（幂等）→ 降级 → 转人工。
- 部分成功：Saga 补偿（如已锁券未下单 → 释放券）。
- 模型超时：返回“正在处理”，后台继续/取消。
- 进程崩溃：Run 状态持久化，重启扫描 `RUNNING` 超时任务。

### 6.9 Agent 评测

- 用固定工具 mock，避免真实副作用。
- 断言工具调用序列/参数，不只断言最终文本。
- LLM-as-judge 评质量，人工抽检。
- 回归：Prompt/模型/工具变更都跑。

---

## 7. 企业实践与常见坑

- 不要让 Agent 直接持有数据库连接/执行 SQL。
- 不要把“退款”做成模型自由决定；必须审批。
- 工具描述含糊 → 模型乱调；描述要像 API 文档。
- 工具返回巨大 JSON → 上下文爆炸；先裁剪/摘要。
- 多 Agent 互相聊天 → 死循环/成本失控；用 Supervisor 有向路由。
- 记忆不校验 → 记住错误偏好；写入要确认。
- 审批绕过 → 直接调内部接口；所有写入口都要鉴权。
- Trace 缺失 → 出错无法复现；run/step/tool 全记。
- 2C2G 上并发 Agent → 线程池/队列隔离，避免拖垮主站。

---

## 8. 验收标准

- 导购 Agent 能按“3 人/100 元/不吃辣/有小孩”生成可解释套餐。
- 下单只生成草稿，确认后才创建订单；重复确认不重复下单。
- 退款 Agent 超过阈值进入审批，审批前不执行。
- 工具参数非法/越权被拒绝，不抛 500。
- 同一 Run 不超过 8 步；失败有明确提示。
- Trace 能回放每一步的输入/输出/耗时。
- 50 条 Agent 评测：工具选择准确率 ≥0.85，参数准确率 ≥0.9，越权 0。
- 进程重启后 RUNNING 任务能恢复或安全失败。

## 9. 面试追问

1. Agent 和 Workflow 怎么选？
2. 工具调用怎么防越权/重复执行？
3. 为什么不用 LangGraph？状态机怎么持久化？
4. 多智能体什么时候值得？怎么防止互相甩锅？
5. HITL 审批怎么设计？超时怎么办？
6. 记忆怎么存？怎么防污染？
7. Agent 绕圈/幻觉怎么处理？
8. 怎么评测 Agent？只看最终答案行不行？
9. MCP 解决什么问题？安全边界在哪？
10. 2C2G 下怎么限制 Agent 资源？
