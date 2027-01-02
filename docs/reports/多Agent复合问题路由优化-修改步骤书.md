# 多 Agent 复合问题路由优化 修改步骤书

> 从“配送费只答一个子问题”到“多意图识别 → WORKFLOW → 覆盖全部子问题”
> 适用项目：真香外卖 · 多商户 AI 外卖平台（sky-take-out）
> 文档版本：v1.0    日期：2027-01-02    基线：main（Phase4 已合并）

## 0. 一页摘要

> **要点**：先看结论：当前“配送费 + 推荐门店 + 菜品”只答了配送费，根因不是多 Agent 工作流坏了，而是请求在 AgentRouter 的规则层被“配送费 → RAG”抢先拦截，根本没进入 WORKFLOW。本步骤书把纯顺序 if 链升级为“多意图/领域识别”，同时补齐 WORKFLOW 计划与领域覆盖验证，修复追问误判，并给元问题单独做确定性回答。

- 首要修复：复合问题不再被单点 FAQ 规则截断，能进入 WORKFLOW 并覆盖全部子问题。
- 同步修复：追问上下文把“别的门店”误当成“别的菜品/配餐”。
- 同步修复：即使路由为 WORKFLOW，计划必须包含识别出的全部领域，缺能力要显式降级，不能静默漏答。
- 相邻修复：“你有没有走多 Agent”这类元问题不由普通 LLM 凭人设乱答，改为确定性的能力/链路说明。
- 交付门槛：单领域行为不回归；225 题回归/验收不下降；custom 与 graph 两种引擎都验证。

## 1. 当前问题与根因

### 1.1 现象（来自日志与截图）

用户在同一会话中问：“请问配送费怎么计算的，然后有没有什么推荐的店面以及其中的菜品”。系统两次回答都只有“金山蜀味牛蛙馆：配送费 ¥6.00，起送 ¥20.00。”，来源为“门店配置”。

| 时间 | 用户请求 | 日志中的路由与结果 |
|---|---|---|
| 16:07:24 / 16:07:40 | 配送费怎么计算，然后推荐门店及菜品（两次） | ai_run：route=RAG，intent=knowledge，tool_name=ragAnswer，confidence=0.90，route_reason=store delivery fact，tool_count=1。仅调用 ragAnswer，无 WORKFLOW / MultiAgent / agent_workflow_* 记录。 |
| 16:10:28 | 有别的店面推荐吗 | route=TOOL，handler=recommendCombo，route_reason=follow-up combo refinement，2.15s。 |
| 16:10:51 | 当前是什么店面 | route=TOOL，handler=getStoreInfo，route_reason=store attribution。 |
| 16:11:06 | 有别的门店推荐吗 | route=TOOL，handler=searchMenu，route_reason=menu recommendation，134ms。 |

### 1.2 根因（代码位置）

1. 规则优先级：`AgentRouter.java:236-238` 的“配送费/起送/运费 ⇒ RAG/FAQ”排在 `AgentRouter.java:241-246` 的“复合任务 ⇒ WORKFLOW”之前；前者命中后直接 return，后者永远没有机会执行。日志中的 confidence=0.90 是规则写死的置信度，不是 LLM 判定分数。
2. 追问规则过宽：`AgentRouter.java:103-109` 在 lastIntent 为 MENU/COMBO/CART 时，只要出现“别的/还有/推荐”等词就转成 TOOL/MENU 或 TOOL/COMBO；因此“有别的门店推荐吗”会被当成“别的菜品/配餐细化”。
3. 复合词覆盖不足、单路由架构：complex 关键词只有“并/再/然后/判断/比较/算一下/先/若/则/如果/对比/分别……”等，缺少“以及/还有/同时/顺便/另外”等；整套路由是顺序 if 链，命中即返回，没有“领域集合 + 多意图”的表达能力。
4. WORKFLOW 计划没有领域覆盖约束：`MultiAgentService.java:261-273` 的 parseRoles 只认 ORDER/REFUND/MENU/URGE，`plannerPrompt()`（约 289-293 行）也只描述这四个专家；没有 STORE 推荐专家、没有 POLICY/RAG 专家。即使路由改对了，也可能缺能力导致仍漏答。
5. 元问题无真实上下文：`AgentRouter` 会把“你是谁/有没有走多 Agent”一类问题归入 DIRECT，交给 `DirectHandler.PERSONA_PROMPT`（`DirectHandler.java:44-50`）生成；该提示词不包含真实架构和本轮路由，模型就会编造“没有多 Agent 架构”。

> **要点**：边界说明：这次不是 SAA Graph、CheckpointNode、MultiAgentOrchestrator 或专家执行坏了；多 Agent 代码已完成 Phase0-4 并合并 main。问题在进入多 Agent 之前的“意图识别与路由判定”，以及进入之后“领域→专家/工具”的覆盖映射。

## 2. 修改目标与非目标

| 类别 | 内容 |
|---|---|
| 修改目标 | 把顺序 if 路由升级为领域集合识别；≥2 个领域且有并列/步骤关系时进入 WORKFLOW；单领域保持原有 TOOL/RAG/CLARIFY 行为；WORKFLOW 计划必须覆盖全部识别领域；复合问题最终回答包含所有子问题；元问题给出确定性的架构/链路答复；225 题回归与验收不下降。 |
| 非目标 | 不重写 Spring AI Alibaba Graph 或自研图引擎；默认引擎仍为 custom；不改变订单/退款/购物车等写操作链路；不让 LLM 覆盖食品安全/售后/转人工等高危规则；不为本次需求引入新的微服务或数据库大改。 |
| 设计原则 | 高危规则优先；规则可解释；LLM 只做候选补充/歧义裁决；任何多意图都必须有领域覆盖校验；所有变化都可开关、可回退、可观测。 |

## 3. 总体方案

### 3.1 目标链路

```
用户消息
  → 高危/强规则检查（投诉、食品安全、明确转人工、门店切换确认等）
  → DomainExtractor 抽取领域集合（ORDER/REFUND/MENU/STORE_INFO/STORE_RECOMMEND/POLICY/COUPON/CART）
  →（可选）LLM 多标签候选（仅在 shadow/低置信度/歧义时影响决策）
  → 路由政策：
       ≥2 领域且有并列/步骤关系 → WORKFLOW
       单领域 → 对应 TOOL / RAG
       无领域 → 小意图分类器 / DIRECT
  → WORKFLOW：WorkflowState 携带 domains 与要求覆盖的专家角色
  → Planner 严格覆盖 → 多专家并行（ORDER/REFUND/MENU/STORE/KNOWLEDGE 等）
  → Compose 汇总 → Validate 领域覆盖校验 → 最终回答
  → ai_run / 应用日志记录 domains、ruleHits、llmDomains、route、handler
```

### 3.2 领域定义与现有能力映射

| 领域 | 典型触发示例 | 模型（route） | 当前可用专家/工具 | 需要补的能力 |
|---|---|---|---|---|
| ORDER | 我的订单、昨天订单、订单状态 | TOOL / WORKFLOW | ORDER 专家；getLatestOrder/getCart | 保持；无需新增工具 |
| REFUND | 退款规则、怎么退、退款申请、售后 | RAG / HANDOFF / WORKFLOW | REFUND 专家；getLatestOrder/searchMenu | 退款实操继续保留安全/人工优先级 |
| MENU | 推荐菜品、有什么菜、菜单、不辣 | TOOL / WORKFLOW | MENU 专家；searchMenu/recommendCombo/getStoreMenu/getStoreInfo | 保持 |
| STORE_INFO | 门店地址、电话、营业时间、配送费/起送 | TOOL / RAG / WORKFLOW | getStoreInfo（已在 MENU/URGE 白名单） | 如进 WORKFLOW，映射到 STORE 专家 |
| STORE_RECOMMEND | 推荐门店、有什么别的店、换一家店 | TOOL / WORKFLOW | findStores 当前只在 ORDER 白名单；还无专门 STORE 专家 | 新增 STORE 专家或明确复用；白名单加入 findStores/getStoreInfo/getStoreMenu |
| POLICY | 配送费怎么算、配送范围、团购规则、发票、退款规则 | RAG / WORKFLOW | 现有 RAG 检索（门店配置/知识库）；多 Agent 链内没有 KNOWLEDGE 专家 | 新增 KNOWLEDGE/RAG 专家，或在 WORKFLOW 前取政策上下文注入 Compose |
| COUPON | 优惠券/团购券规则、我的券 | RAG / TOOL / WORKFLOW | 知识库有券规则；需核对是否有用户券工具 | 优先 RAG；工具能力不足时明确边界 |
| CART | 购物车里有什么、加购 | TOOL / WORKFLOW | getCart；ORDER 专家工具白名单 | CART 领域映射到 ORDER 专家；写操作仍走确认链路 |

## 4. 分步修改步骤

### Step 0：基线与测试基线（约 0.5 天）

- 产出：新增 `AgentRouterTest`（如无则创建），并记录当前 225 题基线与日志。
- 用例先行：先加入本次失败句：“配送费怎么计算的，然后有没有什么推荐的店面以及其中的菜品” → 目标 WORKFLOW；再保留对照：“配送费是多少” → 目标 RAG。
- 涉及文件：`sky-take-out/sky-server/src/test/java/com/sky/ai/router/AgentRouterTest.java`（新建）；不修改业务代码。
- 完成标准：用例在旧代码上能稳定复现失败（复合句被判 RAG），作为后续改造的反证。

### Step 1：领域模型与 DomainExtractor（约 1 天）

- 新增 `com.sky.ai.router.domain` 包：`AiDomain`（ORDER/REFUND/MENU/STORE_INFO/STORE_RECOMMEND/POLICY/COUPON/CART 等）；`DomainHit(domain, confidence, evidence)`；`DomainExtractor`；`DomainDetectionResult(domains, hits, hasConjunction)`。
- 每个领域维护自己的规则表并独立匹配，禁止“匹配第一条就整体返回”；返回所有领域候选和证据词。
- 识别并列/步骤连接词：然后/并且/还有/以及/同时/顺便/再/先…再…；同时识别“先…后…”“分别”“对比”等。
- 上下文感知：传入 lastIntent/上一轮领域；“店/门店/店面/餐厅”优先归 STORE_*，不得被 MENU 追问规则吞掉。
- `RouteDecision`（当前只有 route/intent/confidence/reason/slots）新增 `domains`、`matchedRules`（或先写入 slots，JSON 兼容旧字段）；`AiServiceImpl` 日志中输出 domains/ruleHits。
- 完成标准：DomainExtractor 单测覆盖 8 个领域、复合连接词、追问上下文、误触发排除；“配送费+门店+菜品”抽取到 POLICY + STORE_RECOMMEND + MENU。

### Step 2：AgentRouter 决策政策重构（约 1 天）

- 保留安全/高危优先级：投诉、食品安全、明确人工、强制退款规则、门店切换确认等仍最先判断，不能被多意图覆盖。
- 将“领域数 ≥ 2 且有并列/步骤关系 → WORKFLOW”放在单点 FAQ/门店事实规则之前；单领域仍按现有映射走 TOOL/RAG/CLARIFY。
- 移除/加排除“配送费/起送/运费 → RAG”对复合句的抢先命中；扩充 complex 关键词，至少补“以及/还有/同时/顺便/另外”。
- LLM 改为多标签候选：提示词输出 domains 集合、confidence、reason；可配置：shadow 模式只记录不生效；规则候选为空/低置信度/规则与 LLM 冲突时才影响路由；高危规则始终一票否决。
- 规则与 LLM 合并策略：规则领域 ∪ 高置信度 LLM 新增领域；若合并后 ≥2 个业务领域且有连接词/步骤关系 → WORKFLOW；否则按单领域映射；避免 LLM 在简单 FAQ 上随意多报领域。
- 日志：`ai_run` 的 meta/route_reason 写入 domains/matchedRules/llmDomains；保持 route/handler 兼容字段不变。
- 完成标准：“配送费怎么算…门店…菜品”必须 route=WORKFLOW；单问“配送费是多少”仍 RAG；单问菜单/订单不被误升 WORKFLOW。

### Step 3：修复追问归属与复合规则（约 0.5 天）

- `AgentRouter.byFollowUp`（103-109 行）：MENU/COMBO/CART 的细化规则前先检测“店/门店/店面/餐厅/商家”；命中则不得转成 MENU/COMBO，交 DomainExtractor 或 TOOL/STORE_RECOMMEND。
- 明确区分“有别的菜吗”（MENU）与“有别的门店推荐吗”（STORE_RECOMMEND）。
- 补充回归测试：上轮 lastIntent=MENU 时两句分别走 TOOL/MENU 与 TOOL/STORE_RECOMMEND（或 WORKFLOW）。
- 完成标准：日志中“有别的门店推荐吗”不再出现 handler=searchMenu；除非用户明确说“别的菜品/菜单”。

### Step 4：WORKFLOW 计划与领域覆盖（约 1.5–2.5 天）

这是防止“路由正确但仍漏答”的关键步骤。

1. `WorkflowHandler`：把 `RouteDecision.domains` 放入 `WorkflowState.metadata`（`WorkflowState` 已有 `metadata` Map，无需新增表字段）；KEY 建议：`domains`、`requiredExperts`、`policyQuery`。确认 `GraphStateAdapter`、`CheckpointNode`、`WorkflowRepository` 的序列化会保留 metadata。
2. `MultiAgentService.parseRoles` / `plannerPrompt`（261-273、289-293 行）：计划必须覆盖 required domains；LLM 只能在必选角色之外补充/排序，不允许删掉必选领域；必要时按领域→角色做确定性补齐（例如 POLICY→KNOWLEDGE、STORE_RECOMMEND→STORE）。
3. 新增 STORE 专家角色：使用现有 SpringAiTools 的 findStores/getStoreInfo/getStoreMenu；更新 `WorkflowToolGuard` 角色白名单（STORE：findStores/getStoreInfo/getStoreMenu），同步 `specialistPrompt`/`roleName`/`parseRoles`/图节点测试。
4. POLICY/KNOWLEDGE：在 MultiAgentService 新增 KNOWLEDGE 角色（调用 RagRetriever 检索政策/规则并带引用返回）；若暂不增加角色，则在 WorkflowHandler 预取政策上下文放入 metadata，并保证 Compose 必用。两种方式都要在回答中显式注明“未查到”。
5. COUPON/CART 映射：CART→ORDER 专家 getCart；COUPON→KNOWLEDGE/RAG 规则（若缺用户券工具则明确边界，不编造）。
6. Compose：汇总所有专家结果；必需领域失败时状态 DEGRADED，并在正文写明缺失项，不能只保留成功的一个领域。
7. Validate：增加领域覆盖校验（每个 required domain 是否有结果/证据）；必要时将 missing domains 暴露给指标/日志。
8. 同时验证 custom 与 graph 引擎（`sky.ai.workflow.engine=custom|graph`）；图引擎的 state keys/Checkpoint/GraphStateAdapter 都要传递 domains。
9. 完成标准：“配送费+推荐门店+菜品”最终回答同时包含三块信息；缺任一能力时明确降级说明，不静默漏答；既有 4 专家并行/重试/超时行为不回归。

### Step 5：元问题/能力自述改为确定性回答（约 0.5 天）

- 在 AgentRouter 增加 META/CAPABILITY 识别（多 agent/多智能体/路由/架构/走了哪条/哪个引擎等）；不交给普通 DIRECT LLM 自由发挥。
- 由确定性模板输出：系统有受控多 Agent 工作流（列出能力）；本轮 route/handler/engine 与是否使用 WORKFLOW；避免声称“没有多 Agent 架构”。
- `DirectHandler.PERSONA_PROMPT` 增加约束：不要臆测内部实现和执行链路；无法确认时让用户查看运行记录。
- 验收：问“你有没有走多 Agent”时，回答与实际 `ai_run`/`agent_workflow_run` 一致，而非人设化否认。

### Step 6：测试、验收与性能验证（约 1 天）

- 单元测试：DomainExtractor 各领域/连接词/上下文；AgentRouter 规则优先级与安全规则；追问用例；Planner 必选领域覆盖；STORE/KNOWLEDGE 专家与 ToolGuard。
- 接口验证：8082 启动（custom 与 graph 各一轮），调用 /user/ai/chat 或等价会话接口，检查 ai_run route=WORKFLOW、domains 列表、agent_workflow_run/agent_collab_run 记录。
- 评测：重跑 225 题（regression 200 / acceptance 24 / online 1），要求均不下降；额外加入本轮验收用例（见第 5 节）。
- 性能：对比基线 P95 与 LLM 调用次数；增加领域/专家带来的延迟需有记录；超时必须降级而非挂起。

### Step 7：开关、灰度和回退（约 0.5 天）

- 新增开关（复用或扩展 `AiRouterProperties`）：multi-intent 开关、LLM 多标签/影子模式开关、阈值；默认先 shadow，再切生效。
- 灰度顺序：shadow 记录新旧路由差异 → 抽样确认 → 生效；按需关闭 LLM 多标签回到纯规则。
- 回退：关闭 multi-intent/LLM 开关即可回到旧规则顺序；WORKFLOW 领域覆盖失败时保留 Custom 兜底与显式降级；不删除旧规则。
- 本次 MVP 不需要表结构迁移（domains 放在 metadata/日志）；若要在 ai_run 中可 SQL 过滤 domains，可后续加列（V58）而非本次前置条件。

## 5. 验收用例矩阵

| # | 用户输入 | 上下文 | 期望领域 | 期望路由 | 回答/行为要点 |
|---|---|---|---|---|---|
| 1 | 配送费是多少 | 无 | POLICY | RAG/FAQ | 只答配送费规则，不误升 WORKFLOW |
| 2 | 配送费怎么计算的，然后有没有什么推荐的店面以及其中的菜品 | 无 | POLICY + STORE_RECOMMEND + MENU | WORKFLOW | 同时包含配送费、推荐门店、菜品；日志有 WORKFLOW/多 Agent 记录 |
| 3 | 有别的门店推荐吗 | lastIntent=MENU/COMBO | STORE_RECOMMEND | TOOL/STORE_RECOMMEND 或 WORKFLOW | 返回其他门店列表，不得回答成“换一个菜” |
| 4 | 有别的菜吗 | lastIntent=MENU | MENU | TOOL/MENU | 菜单/菜品列表，保持原行为 |
| 5 | 帮我查询下昨天的订单，然后推荐一下不辣的菜品 | 无 | ORDER + MENU | WORKFLOW | 订单状态 + 不辣菜品都要答，避免时间/事实编造 |
| 6 | 你好 / 你是谁 / 你走了哪条链路 | 无 | META | DIRECT（确定性能力/链路说明） | 描述真实架构/本轮 route；不说“系统没有多 Agent” |
| 7 | 退款一直不到账 | 无 | REFUND/AFTER_SALE | HANDOFF/售后 | 安全规则优先，不被多意图覆盖 |

## 6. 主要涉及文件

| 类型 | 文件 | 改动 |
|---|---|---|
| 新增 | src/main/java/com/sky/ai/router/domain/AiDomain.java、DomainHit.java、DomainExtractor.java、DomainDetectionResult.java | 领域定义与多标签规则抽取 |
| 修改 | src/main/java/com/sky/ai/router/AgentRouter.java、RouteDecision.java | 优先级调整、多意图判定、LLM 多标签候选、输出 domains/matchedRules |
| 修改 | src/main/java/com/sky/service/impl/AiServiceImpl.java | 把 domains 传递给 WorkflowHandler/日志，兼容现有 meta |
| 修改 | src/main/java/com/sky/ai/router/WorkflowHandler.java、com/sky/ai/workflow/WorkflowState.java | 把 domains/requiredExperts 放进 WorkflowState.metadata 并确认序列化 |
| 修改 | src/main/java/com/sky/agent/service/MultiAgentService.java | parseRoles/plannerPrompt/专家提示支持 STORE、KNOWLEDGE；领域覆盖约束 |
| 修改 | src/main/java/com/sky/ai/workflow/WorkflowToolGuard.java、com/sky/ai/agent/SpringAiTools.java | STORE 角色工具白名单；新角色工具校验与测试 |
| 修改/新增 | src/main/java/com/sky/ai/router/DirectHandler.java 或新 META Handler | 元问题确定性回答/提示词约束 |
| 新增/修改 | src/test/java/.../AgentRouterTest.java、DomainExtractorTest.java、MultiAgentServiceTest.java、WorkflowToolGuardTest.java | 规则、领域、覆盖、guard 单测 |

## 7. 风险与回退

| 风险 | 影响 | 缓解措施 |
|---|---|---|
| 多报领域导致 WORKFLOW 过多 | 延迟/成本上升，简单问题变慢 | LLM 候选阈值+shadow 对比；单领域且规则高置信时不走 LLM；限制专家数量/超时 |
| STORE/KNOWLEDGE 专家能力缺失 | 路由进了 WORKFLOW 仍答不全 | Step4 前先核对并补齐工具/角色；缺失时显式 DEGRADED，不静默漏答 |
| 安全/售后规则被多意图覆盖 | 投诉/退款风险 | 高危规则永远最先执行并一票否决；加入回归用例 |
| custom/graph 行为不一致 | 切换引擎后问题复现 | 共享 MultiAgentService/领域 metadata；两种引擎分别跑通同一验收用例 |
| 路由回归/判断波动 | 原单领域问题误升 WORKFLOW | 225题回归+验收；单领域白名单用例；开关可一键回退旧规则 |

## 8. 工作量与分阶段落地建议

| 阶段 | 内容 | 估算 | 产出 |
|---|---|---|---|
| P0（热修，可选） | 仅调整配送费规则优先级/复合排除、byFollowUp 门店排除，先止损 | 0.5 天 | 临时代码修复+回归用例 |
| P1（路由主改） | Step0–Step3：领域抽取、路由政策、追问修复、LLM 候选 shadow | 2.5 天 | 路由单测、shadow 对比结果 |
| P2（覆盖主改） | Step4–Step5：WORKFLOW 领域覆盖、STORE/KNOWLEDGE 专家、元问题确定性回答 | 2–3 天 | 多专家覆盖通过、custom/graph 验证 |
| P3（验证收尾） | Step6–Step7：225 题回归、性能、灰度开关、文档更新 | 1.5 天 | 验收报告、开关默认配置 |

> **要点**：最终验收口径：复合问题必须进入 WORKFLOW 且回答覆盖全部子问题；单领域问题行为不变；高危售后规则不被覆盖；custom 与 graph 都通过；225 题回归/验收/在线全部不下降；任何未知/失败领域必须显式降级，不编造。

## 附录：当前基线事实（便于对齐）

- 多 Agent 工作流已完成 Phase0-4 并合并 main；近期提交包括 Phase4 Step4 `d415735` 与 Step5 `db61bd5`；默认 `sky.ai.workflow.engine=custom`，`sky.ai.workflow.shadow=false`，`max-iterations=2`。
- 现有 4 个专家：ORDER / REFUND / MENU / URGE；`MultiAgentService.parseRoles` 仅识别这四个角色，`plannerPrompt` 只描述这四个专家。
- ToolGuard 当前角色工具表：ORDER(getLatestOrder/getCart/findStores)、REFUND(getLatestOrder/searchMenu)、MENU(searchMenu/recommendCombo/getStoreMenu/getStorePromotion/getStoreInfo)、URGE(getLatestOrder/getStoreInfo)。
- 本步骤书不直接改代码；按步骤实施前建议先拉取最新 main、确认工作区无未提交改动，再逐 Step 提交。
