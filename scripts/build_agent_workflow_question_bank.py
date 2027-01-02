# -*- coding: utf-8 -*-
"""生成 Agent 工作流升级面试题库 xlsx。"""
from pathlib import Path
from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side

OUT = Path(r"D:\ai_delivery_platform\docs\reports\agent_workflow_upgrade_question_bank.xlsx")

HEADERS = ["面试题", "考察点", "回答思路", "我的回答模板", "面试官可能追问", "追问回答模板", "绝对不要说", "技术外延/模板"]

# 每行: 面试题, 考察点, 回答思路, 我的回答模板, 面试官可能追问, 追问回答模板, 绝对不要说, 技术外延/模板
ROWS = [
(
"Q01【项目背景】为什么要做这次多 Agent 工作流升级？原来的实现解决不了什么？",
"问题定义、现状认知、需求真实性",
"先讲原来能跑，再讲五个问题，最后说升级目标与边界",
"原来的 WORKFLOW 其实已经能跑：WorkflowHandler 调 MultiAgentService，里面是写死的 Planner → 3 线程并发专家 → Composer。它能用，但有五个问题：流程写死没有条件边/循环；只有最终 trace_json，没有节点级 checkpoint；HITL 弱；所有专家共用同一套工具、主要靠 Prompt 约束；节点级可观测也不足。这次升级是把“编排层”从写死改成状态图，同时补工具隔离、持久化恢复和人工介入，不是重写整个系统，也不改工具和 RAG 的业务逻辑。",
"1. 现有实现能不能直接用？\n2. 为什么不能只加几个 if-else？\n3. 这次升级不做行不行？",
"追问1：能直接跑，这次是升级不是修复故障。\n追问2：简单分支用 if-else 可以，但跨节点恢复、并发状态合并、人工暂停审批和节点级观测，需要在状态和生命周期层面解决。\n追问3：业务不变也能不做，但当前这五个问题是真实存在的，升级收益是更可控、可恢复、可审计。",
"不要说“原来完全不能用”“我为了追新框架而升级”“这是微服务改造”；也不要说“已经上线生产、全量并发”。",
"现状类：MultiAgentService.java、WorkflowHandler.java；\n设计文档：多Agent工作流升级-设计需求与实施步骤说明书.docx；\n五个不足：流程写死、无节点 checkpoint、HITL 弱、工具共用、可观测不足",
),
(
"Q02【概念边界】TOOL、RAG、多 Agent 分别解决什么问题？为什么有其中一个不够？",
"概念清晰度、架构定位、不把多 Agent 说成万能",
"三者边界 → 各自例子 → 本项目怎么分工",
"工具是“做事/查实时事实”，比如查订单、查购物车、查门店；RAG 是“查规则和知识”，比如配送范围、团购券怎么用；多 Agent 是“把跨领域的复合问题拆给几个专家并行查，再汇总成一个结论”。比如“帮我查最近订单，看退款政策，再推荐不辣的菜”：订单、退款、菜单三个专家各做一段，最后 Composer 合成。简单问题还是走 DIRECT/RAG/TOOL，不会全部塞给多 Agent。",
"1. 一个 Agent 带全部工具不也能做吗？\n2. 多 Agent 是不是更智能？\n3. 什么情况下不该用多 Agent？",
"追问1：能，简单问题一个 Agent 足够；复杂跨领域问题才拆，目的是角色隔离、并行和可观测。\n追问2：不是更智能，是工程上更可控；模型没有变强，只是编排更清楚。\n追问3：单工具、单知识域、时延敏感的问题不该走 WORKFLOW。",
"不要说“多 Agent 一定比单 Agent 强”“Agent 可以自己决定一切”“工具和 RAG 都没用了”。",
"AgentRouter 六分支：DIRECT/RAG/TOOL/WORKFLOW/CLARIFY/HANDOFF；SpringAiTools 8 个只读工具；RagHandler/RagRetriever；WorkflowHandler",
),
(
"Q03【现状】原来的 MultiAgentService 具体怎么跑？核心问题是什么？",
"代码理解、真实实现细节、是否自己写过",
"入口 → run 创建 → Planner → 并行专家 → Composer → 持久化",
"WorkflowHandler 收到 WORKFLOW 路由后调用 MultiAgentService.collab。它先在 agent_collab_run 里建一条 RUNNING 记录，然后调 LLM 生成角色清单（最多 3 个，ORDER/REFUND/MENU/URGE），一个固定 3 线程池并发调用专家，每个专家是一次独立 ChatClient 调用，使用同一个 SpringAiTools 工具对象，最多重试 2 次、共享 30 秒总超时，最后 Composer 把结果合成 1–3 句回答，写回 plan_json/trace_json/result/status。问题是流程节点写死、没有检查点、没有并行的工具权限隔离，trace 也只有最终 JSON。",
"1. 为什么专家最多 3 个？\n2. trace_json 里有什么？\n3. 失败时怎么降级？",
"追问1：控制延迟和成本，同时避免并行太多结果难汇总。\n追问2：每个专家的 role/roleName/answer/tools/status/attempts/error，以及 plan/result/status。\n追问3：专家失败标 FAILED/TIMEOUT，其他成功专家继续，Composer 汇总并在结果里标 DEGRADED；全部失败/异常回退到旧引擎或兜底文案。",
"不要说“我有状态图、检查点、HITL”来指代旧实现；旧实现是写死 Supervisor-Specialist。也不要说“专家工具互相隔离了”，那是 Phase 2 才补的。",
"agent_collab_run（V26）；MultiAgentService.createRun/runParallelSpecialists/finishRun；SpringAiAgent.runWithPrompt；测试 MultiAgentServiceTest 5 个",
),
(
"Q04【选型】为什么选 Spring AI Alibaba Graph，而不是 Python 的 LangChain/LangGraph？",
"技术选型、成本/收益、工程化意识",
"语言栈与部署 → 生态优缺点 → 做了什么验证 → 兜底方案",
"我的后端是 Java/Spring Boot/Spring AI，LangGraph 生态强但主要在 Python，引进项目要加一层 Python sidecar，多了网络、部署、鉴权、监控的复杂度；Spring AI Alibaba Graph 是 Java 原生图编排，和我现在的 Spring AI 模型、工具调用同栈，部署上是同一个 jar。为了不拍脑袋，我先写了一个独立 PoC：并行分支、AppendStrategy 合并、条件边、interruptBefore + MemorySaver 恢复都跑通了，才继续接入。",
"1. LangGraph 更成熟，为什么不选？\n2. 你怎么知道 SAA Graph 适合？\n3. 以后想拆 Python 服务怎么办？",
"追问1：生态确实更强，但当前收益是图编排，语言栈和运维成本更重要；未来如果 AI 服务独立成 Python 部署，再考虑 LangGraph。\n追问2：先 PoC 再集成，且保留自研轻量图引擎兜底，不把业务押死在一个框架上。\n追问3：预留 MultiAgentOrchestrator 接口和 engine 开关，将来换实现不换上层接口。",
"不要说“LangChain 过时了”“SAA Graph 最强/最成熟”“我没验证就上了”。",
"PoC：poc/agent-workflow-graph-poc；接口：MultiAgentOrchestrator；文档：工作流升级PoC结论.md；配置：sky.ai.workflow.engine",
),
(
"Q05【兼容风险】SAA Graph 官方对齐 Boot 3.5.8–3.5.10 / Spring AI 1.1.2，你们是 Boot 3.5.15 + Spring AI 1.1.8，怎么处理？",
"诚实边界、风险评估、版本冲突应对",
"承认版本表不一致 → PoC 验证 → 锁定依赖 → 集成复验 → 回退方案",
"这个问题确实存在，我没有假装官方完全支持。我的处理是：第一，PoC 用当前项目实际版本组合跑通核心能力；第二，依赖版本锁定在父 POM 里；第三，真正接入 Spring 上下文后再跑集成和 225 题回归；第四，如果出现兼容问题，B 方案是自己实现一个轻量图引擎，或者保留 custom 引擎，不影响主业务。",
"1. PoC 通过就代表没有风险吗？\n2. 如果启动报错怎么办？\n3. 怎么发现兼容性问题？",
"追问1：不代表，所以我还做应用启动、8082 冒烟和回归评测，接口和行为都要验证。\n追问2：依赖装配和启动失败就走 feature flag 回退 custom，不能让下单主链路一起挂。\n追问3：用健康检查、启动日志、回归用例和故障演练共同发现。",
"不要说“完全兼容”“官方支持”“测试过了肯定不会出问题”。",
"spring-ai-alibaba-graph-core 1.1.2.2；Spring Boot 3.5.15；Spring AI 1.1.8；PoC 测试 2 个；design doc 的版本兼容章节",
),
(
"Q06【状态图设计】你的 StateGraph 节点、条件边和并行怎么设计的？",
"图编排理解、节点/边/状态设计能力",
"先画主链路，再说分支条件，最后说并行在哪里",
"主链路是 loadState → plan → 条件判断 → 专家执行 → compose → validate → 条件判断 → end 或 human_gate。条件边由代码判断：计划为空或没有可用角色就走 human_gate；validate 失败根据重试次数决定重试或降级；needHuman 为真时走 human_gate。并行目前放在 ExpertNode 内部复用原来的 runParallelSpecialists，把 ORDER/REFUND/MENU/URGE 并发跑完再统一返回；图这一层先把节点串好、条件边和状态传清楚，后续也可以拆成独立的专家节点。",
"1. 为什么不是每个专家一个节点？\n2. 条件边是谁决定的？\n3. validate 失败后怎么走？",
"追问1：当前为了先保持行为兼容，并行沿用原服务；拆节点需要处理并行分叉和 reducer，是下一档增强。\n追问2：条件边是 Java 代码判断，不让 LLM 自己决定，避免不可预期。\n追问3：失败先重试；达到 maxIterations 后可返回降级回答或走人工兜底。",
"不要说“图里已经有 4 个并行节点”“模型自己决定下一步”“Graph 会保证一定成功”。",
"StateGraph、OverAllState、CompileConfig、LoadStateNode/PlanNode/ExpertNode/ComposeNode/ValidateNode/HumanGateNode/EndNode；runParallelSpecialists；maxIterations=2",
),
(
"Q07【状态设计】为什么把状态显式放进 State，而不是继续用 ThreadLocal 和散落的字段？",
"状态管理、跨线程/跨进程意识、可恢复设计",
"对比 ThreadLocal 局限 → State 作用 → 本项目现状",
"ThreadLocal 适合单次调用的临时收集，比如 SpringAiTools 收集工具调用轨迹，它不能跨节点、跨线程、更不能跨进程恢复。状态图需要把 userId、storeId、message、plan、roles、agents、answer、status、needHuman、迭代次数等显式放进 State，每个节点读它、写它，才能做 checkpoint 和恢复，也方便观测。业务状态放 State，ThreadLocal 只保留为工具回调中的临时技术细节。",
"1. 状态太大怎么办？\n2. 敏感数据能不能放进 state_json？\n3. 多人并发会不会串状态？",
"追问1：只放恢复必需的字段，工具原始大输出裁剪，trace 和 state 分开，后续加 TTL 和清理。\n追问2：不放密钥、密码、完整敏感信息；只放必要 ID 和摘要。\n追问3：每一次运行独立 State 对象和 runId，不共享可变状态。",
"不要说“我完全不用 ThreadLocal 了”“把整个数据库/消息全塞 state 里”“state 已经能无限保存”。",
"WorkflowState 字段：userId/storeId/message/conversationId/runId/traceId/plan/agents/result/status/degraded/successCount/failedCount/attempts/needHuman/humanTaskId/error/metadata；SpringAiTools ThreadLocal COLLECTED",
),
(
"Q08【状态合并】并行专家的结果怎么合并？Reducer/KeyStrategy 怎么选？",
"状态合并、并发覆盖、KeyStrategy",
"先说风险 → 当前怎么避免 → 框架能力",
"多个并行分支如果同时写同一个 key 会互相覆盖。当前我的做法是 ExpertNode 内部并行跑完，一次性返回完整的 agents/successCount/failedCount，不让多个节点同时写业务字段；状态策略用 ReplaceStrategy 整体替换。SAA Graph 也支持 AppendStrategy/自定义 reducer，PoC 里验证过并行追加；如果以后拆成独立节点并行，就要给 agents 配 AppendStrategy 或自定义 reducer，不能继续简单覆盖。",
"1. AppendStrategy 有什么坑？\n2. 并发写同一个 key 会怎样？\n3. 状态里 list 越来越大怎么办？",
"追问1：重复执行或重试可能重复追加，必须配合 runId/node 去重或幂等。\n追问2：后者覆盖前者，结果丢失，所以当前并行结果先在节点内部聚合。\n追问3：限制条数、只保留摘要，原始结果落日志或单独表。",
"不要说“随便写没问题”“框架会自动帮我合并所有状态”。",
"KeyStrategy、ReplaceStrategy、AppendStrategy、OverAllState、StateGraph 构造；PoC WorkflowGraphPocTest",
),
(
"Q09【防循环】状态图怎么防止死循环或无限重试？",
"边界条件、递归控制、工程防线",
"图级限制 + 业务级限制 + 失败兜底 + 监控",
"有三层：图编译设置 recursionLimit 防止框架层无限执行；业务状态里 maxIterations=2，validate 失败/重试次数到了就结束或降级；最后整段编排外面有异常捕获和超时兜底，回退 custom 或给固定兜底文案。测试也覆盖空计划、人工兜底、图失败回退等分支。",
"1. 递归上限设多少？\n2. 超过上限怎么给用户提示？\n3. 怎么知道发生了循环？",
"追问1：当前 maxIterations=2，编译 recursionLimit 留余量；这是业务配置，不是写死的无限。\n追问2：走降级/人工兜底，不抛 500，不把内部堆栈给用户。\n追问3：日志记录 runId、iterations、节点状态和失败原因，后续接 node_run 观测。",
"不要说“框架保证不会死循环”“不可能超时”“重试无限次直到成功”。",
"CompileConfig.recursionLimit、WorkflowProperties.maxIterations、retry maxAttempts；GraphMultiAgentOrchestrator catch 回退 CustomMultiAgentOrchestrator",
),
(
"Q10【容错降级】专家超时、失败、降级怎么处理？",
"超时/重试/降级、并发协调、用户可感知行为",
"每专家策略 → 总时限 → 局部失败 → 全部失败",
"每个专家默认最多尝试 2 次，两次之间短暂退避，所有专家共享一个总时限，默认 30 秒；超时的 Future 会被取消，失败标 FAILED/TIMEOUT 并记到 trace。只要还有专家成功，Composer 就基于成功结果合成，回答标明 degraded；全部失败或编排异常就回退 custom/兜底文案。不会因为一个专家超时让整个请求 500。",
"1. 为什么用共享总时限？\n2. 重试 2 次够吗？\n3. 降级后用户能知道吗？",
"追问1：防止 3 个专家串行等待叠加成 75 秒；总时限保证请求预算。\n追问2：可以配置，默认 2 是延迟和成功率折中，监控后调。\n追问3：内部状态有 degraded，答案会说明不确定性/人工兜底，不假装完整。",
"不要说“永不超时”“失败自动重跑无限次”“降级后跟正常结果完全一样”。",
"MultiAgentService maxAttempts=2、specialistTimeoutMs=30000、RETRY_BACKOFF_MS；WorkflowResult degraded/failedCount；测试 timeoutReturnsDegraded、partialExpertFailure",
),
(
"Q11【Planner】Planner 怎么拆专家？为什么最多 3 个角色？",
"任务分解、角色约束、避免模型失控",
"固定角色 → JSON 输出 → 兜底规则 → 上限控制",
"Planner 的提示词要求只从 ORDER/REFUND/MENU/URGE 四个角色里选，输出角色清单；parseRoles 做保守解析，解析失败按关键词兜底选角色，最多取 3 个。角色数量受控是为了控制延迟、成本和结果可汇总性；如果一个问题不需要三个专家，就少选。专家只能做只读工具调用，不能自己生成新角色或执行写操作。",
"1. Planner 解析失败怎么办？\n2. 为什么不让 LLM 动态造角色？\n3. 多选的角色之间怎么分工？",
"追问1：解析失败走关键词兜底，再不行转人工/直接回答。\n追问2：动态角色会带来工具权限和可观测不可控，当前是受控编排。\n追问3：按订单、退款、菜单、催单固定职责，每个专家拿自己的工具白名单。",
"不要说“模型想怎么拆就怎么拆”“已经实现自主多 Agent 自治”。",
"plannerPrompt、parseRoles、fallbackRole；角色白名单 Tools；MultiAgentServiceTest",
),
(
"Q12【场景举例】举一个真正走 WORKFLOW 的例子，节点分别做什么？",
"能不能把技术落到业务场景、是否理解端到端",
"选一个跨域请求 → 展示计划/专家/汇总/校验 → 说边界",
"比如用户问“帮我查最近一笔订单，看看退款规则，再推荐几个不辣的菜”。Router 觉得这是一句话跨了订单、政策、菜单，走 WORKFLOW。loadState 把 userId/storeId/message 放进去；PlanNode 决定 ORDER、REFUND、MENU；ORDER 调 getLatestOrder/getCart 拿订单事实；REFUND 调 getLatestOrder/searchMenu 查退款规则；MENU 查菜单并推荐不辣菜；Compose 把订单事实、政策、推荐合成一句话；Validate 检查门店、引用和越权；如果涉及真正退款/写操作，只给用户提示或走前端/审批，不让专家执行。",
"1. 这个例子如果订单查不到会怎样？\n2. 退款申请会让 Agent 直接执行吗？\n3. 这例子为什么不直接走 TOOL？",
"追问1：ORDER 返回空事实要明确说明查不到，不编订单号；其他专家继续或走人工。\n追问2：不会。工具只读，写操作走已有业务接口/审批，AI 只解释流程。\n追问3：它跨三个领域且需要综合，单个 TOOL 无法同时查订单、规则、推荐。",
"不要说“Agent 会自动帮我退款/取消订单”“专家直接操作数据库/写库”。",
"AgentRouter WORKFLOW → WorkflowHandler → Graph/Custom；SpringAiTools：getLatestOrder/getCart/searchMenu/recommendCombo；AnswerVerifier",
),
(
"Q13【安全】工具权限为什么不能只靠 Prompt？ToolGuard 具体拦什么？",
"安全边界、纵深防御、不是只做提示词",
"Prompt 不可靠 → 服务端校验 → 具体规则 → 双保险",
"Prompt 只是软约束，模型可能绕过或误调用；真正权限要在服务端。我的 WorkflowToolGuard 会在执行前检查：role 是否在工具白名单、userId 是否一致、上下文 storeId 与参数 storeId 是否一致（上下文有值时）、参数枚举/长度等；越权就记审计日志，enforce 模式直接抛异常拒绝。SpringAiTools 每个工具执行前也调一次 guard，ToolRegistry 旧路径也接；同时按角色过滤 ToolCallback，形成两层防线。",
"1. 你拦了哪些具体场景？\n2. 为什么工具层和ToolRegistry都要拦？\n3. audit模式还有什么用？",
"追问1：ORDER 调 searchMenu 被拒，MENU 调 getLatestOrder 被拒，跨 storeId 门店菜单被拒。\n追问2：不同入口可能走不同调用路径，把 guard 放在工具执行前最稳；ToolRegistry 管旧入口，SpringAiTools 管专家链。\n追问3：audit先只记录不破坏，用于灰度观察误判，确认后再强制。",
"不要说“Prompt 写清楚了所以安全”“只靠前端校验”“没有人会乱调”。",
"WorkflowToolGuard.evaluate/assertAllowed；ToolGuardViolationException；audit/enforce；SpringAiTools 8工具；ToolRegistry；SpringAiAgent callbacksForRole；WorkflowToolGuardTest 10",
),
(
"Q14【灰度】audit 和 enforce 两种模式为什么都要？怎么切换？",
"渐进上线、变更风险、可观测数据",
"audit 观测 → 风险评估 → 调整规则 → enforce → 保留开关",
"直接上 enforce 最大风险是规则写错导致正常专家被拒，所以先开 audit：工具照常执行，只记日志。实际 audit 跑出来发现 ORDER 调了 searchMenu、REFUND/MENU 交叉用工具，还有一个上下文没有 storeId 导致显式 storeId 参数被误判的问题。修完规则后切 enforce，再跑同一套脚本，guard 日志 0 条、专家调用都在白名单里、collab 成功。开关是 sky.ai.workflow.tool-guard-mode，配置可切回 audit。",
"1. audit 是不是等于没防护？\n2. 怎么确认 enforce 没误杀？\n3. 日志量太大怎么办？",
"追问1：对，audit 只观察不拦；它是上线前验证步骤，不是最终态。\n追问2：跑回归/冒烟，对照专家工具清单和成功失败计数；测试专门验证白名单通过和被拒。\n追问3：只记录违规事件和必要字段，不打印完整敏感参数，后续聚合监控。",
"不要说“audit 模式已经安全了”“切换 enforce 没风险”“日志里 Warning 就是业务失败”。",
"application.yml sky.ai.workflow.tool-guard-mode；Phase2 audit 日志 16 条违规，enforce 0 条；测试 WorkflowToolGuardTest",
),
(
"Q15【边界理解】上下文没有 storeId 时允许参数传 storeId，这不是放开了吗？",
"边界条件、数据模型理解、不要机械套规则",
"区分公开/绑定用户的只读工具 → 说明规则 → 指出未来加写工具要更严",
"规则是：上下文有 storeId 时必须一致；上下文没有（比如某些非门店工作流入口）允许工具显式传 storeId，但要同时满足 userId 一致和工具只读。现在这些工具要么是查当前用户自己的订单/购物车，要么是公开门店菜单/门店信息，没有写操作；如果以后接写工具或敏感数据，就必须强制上下文非空或再加 DataScope 校验。我做的是当前最小合理规则，不是无脑全放。",
"1. 那我能不能查别家店的菜单？\n2. 用户订单会不会越权？\n3. 以后接支付怎么办？",
"追问1：菜单/门店信息本来就是公开查询；敏感数据不能这样做。\n追问2：getLatestOrder/getCart 按 userId 查，不是按 storeId 越权查别人；订单归属还有校验。\n追问3：写操作不允许工具直接执行，走原有业务接口、审批和权限校验。",
"不要说“没问题，绝对安全”“已经是最终权限模型”。",
"DataScopeService；当前 8 个 SpringAiTools 都是只读；guard 参数规则；WorkflowToolGuardTest explicitStoreIsAllowedWhenContextHasNoStore",
),
(
"Q16【代码实现】Spring AI 按角色注入工具怎么做的？旧的 runWithPrompt 怎么兼容？",
"框架使用、代码改造能力、兼容意识",
"旧方法保留 → 新方法接角色 → ToolCallbacks 过滤 → toolContext 注入",
"SpringAiAgent 原来 runWithPrompt 里是 `.tools(springAiTools)`，所有工具都给模型。现在新增 runWithPromptForRole 重载，内部用 `ToolCallbacks.from(tools)` 拿全部 ToolCallback，再按 ToolGuard 的角色白名单过滤，通过 `.toolCallbacks(过滤后的集合)` 注册；toolContext 里加上 userId、storeId、role、collector。老的 runWithPrompt 签名和行为保留给旧调用，MultiAgentService 的专家调用改走带 role 的新方法；SpringAiTools 里的工具执行前仍有 guard 兜底。",
"1. 怎么拿到工具名？\n2. audit模式为什么还传全部工具？\n3. 工具过滤和guard是不是重复？",
"追问1：ToolCallback.getToolDefinition().getName() 和 guard 的白名单比较。\n追问2：audit阶段要看真实模型会调哪些越权工具，所以传全部只记录；enforce才按角色过滤。\n追问3：过滤减少模型误调，guard是服务端最后防线，两层配合不重复。",
"不要说“Spring AI 自动按角色隔离”“注解写了就安全”“老方法删掉也无所谓”。",
"SpringAiAgent.runWithPromptForRole / callbacksForRole；ToolCallbacks.from；ChatClient.prompt().toolCallbacks；pom Spring AI 1.1.8",
),
(
"Q17【职责划分】MultiAgentService 和 GraphMultiAgentOrchestrator 各自负责什么？",
"模块边界、重构能力、不要一锅烩",
"共同能力 vs 编排层 → 接口隔离 → 兼容旧实现",
"MultiAgentService 继续负责业务级能力：createRun/finishRun 写 agent_collab_run、planner/composer 提示词、角色解析、并行专家执行、重试超时和降级；GraphMultiAgentOrchestrator 只负责状态图编排：节点、条件边、状态流转。CustomMultiAgentOrchestrator 把旧的 MultiAgentService 委托成接口实现。上层 WorkflowHandler、AgentCollabController、AiServiceImpl 只依赖 MultiAgentOrchestrator 接口，不关心底下是 custom 还是 graph。",
"1. 为什么不让 GraphOrchestrator 直接操作数据库？\n2. 以后要新增引擎怎么做？\n3. 这个重构怎么保证不出问题？",
"追问1：编排层尽量纯粹，数据持久化交给 WorkflowRepository/Service；职责清晰、更好测试。\n追问2：实现同一个 MultiAgentOrchestrator 接口，配置 engine 选择即可。\n追问3：先抽接口和 custom 适配器，行为完全保持，测试对比旧输出 9 个字段不变。",
"不要说“我已经把 MultiAgentService 删了/功能都搬走了”。",
"MultiAgentOrchestrator、CustomMultiAgentOrchestrator、GraphMultiAgentOrchestrator、WorkflowResult.toMap；Phase1 commit 6f32e61",
),
(
"Q18【兼容性】接口返回格式怎么保证不变？旧前端/调用方怎么办？",
"接口契约、兼容性测试、工程成熟度",
"先定字段 → 适配层 → 回归 → 开关",
"`/user/agent/collab` 的返回字段沿用原来的 9 个：id、plan、agents、result、status、degraded、successCount、failedCount、attempts。WorkflowResult.toMap() 专门把新对象转回旧结构；新增的 runId/traceId/needHuman 只放在结果对象内部，不往接口外层加，避免破坏调用方。测试里有专门断言旧 map 和新对象序列化结果一致；custom/graph 都走同一接口，所以旧页面不用改。",
"1. 新字段怎么暴露？\n2. 旧接口万一有人依赖顺序？\n3. 怎么测兼容？",
"追问1：后续如果要暴露新字段，先加开关/新接口版本，不直接改变旧契约。\n追问2：JSON 对象字段顺序不作为契约，TypeScript/Map 按 key 读；测试校验 key/value 集合。\n追问3：WorkflowOrchestratorTest 的 custom 委托测试断言旧 9 字段 map 一致，Phase1 8082 冒烟也比对过。",
"不要说“接口随便改，前端会适配”“已经全面替换旧接口”。",
"WorkflowResult.toMap 9 keys；WorkflowOrchestratorTest；AgentCollabController；Phase1 smoke logs/phase1_collab_smoke_utf8.json",
),
(
"Q19【开关回退】engine=custom/graph 怎么切换？默认用哪个？出问题怎么退？",
"可运维性、发布策略、默认安全",
"默认安全 → 配置切换 → 失败自动回退 → 数据兼容",
"现在 application.yml 默认 `sky.ai.workflow.engine: custom`，这样代码上线但行为不变；要试 graph 时通过配置或启动参数设 `engine=graph`，还保留 `shadow=false` 和 `tool-guard-mode`。Graph 编排里如果异常会 catch 后调用 CustomMultiAgentOrchestrator 兜底；启动时如果依赖/配置有问题，graph bean 会快速失败或回退 custom。数据层 V57 是加法表，不改旧表字段，回退不会丢旧数据。",
"1. 为什么默认不直接 graph？\n2. 怎么验证回退真的有用？\n3. 回退时用户会看到什么？",
"追问1：新引擎先试点、风险隔离；旧引擎行为经过大量测试，默认 custom 保证主链路。\n追问2：测试模拟图异常断言回退 custom 并返回结果；上线后看日志 fallback 统计。\n追问3：用户看到的是正常兜底回答而不是 500，内部日志标记 FALLBACK。",
"不要说“已经默认切 graph”“回退就是重启一下那么简单不用测”“graph 已经完全替代 custom”。",
"WorkflowProperties.engine 默认 custom；WorkflowEngineConfiguration @ConditionalOnProperty；GraphMultiAgentOrchestrator catch 回退；GraphMultiAgentOrchestratorTest graphFailureFallsBackToCustom",
),
(
"Q20【概念】checkpoint 是什么？和 trace_json 有什么区别？为什么不能只存 trace_json？",
"状态恢复与审计记录的区别、基础概念",
"checkpoint=可恢复快照；trace=执行日志；各自用途",
"checkpoint 是每一步节点执行后，保存一份可继续执行的完整状态，用来做断点恢复和 resume；trace_json/agent_collab_run 是执行过程和结果记录，用于看发生了什么、汇报、排障，不能被程序还原成一个可继续跑的 State。只有最终 JSON 的话，进程重启后不知道中间节点做到哪一步，只能从头再跑，还会重复调 LLM 和工具。所以两者都要：trace 供人看，checkpoint 供程序恢复。",
"1. checkpoint 存哪？\n2. 每个节点都存会不会太大？\n3. 能不能直接用 trace 恢复？",
"追问1：V57 的 agent_workflow_checkpoint，按 runId+version 版本化，state_json 存状态。\n追问2：只存恢复必要状态，大输出截断/另存，后续加 TTL 清理；这是设计考虑。\n追问3：trace 是结果视图，字段和语义不够；恢复需要完整状态机和节点位置，不能硬转。",
"不要说“checkpoint 就是把最终结果存一遍”“trace_json 能直接 resume”“已经全量上线 checkpoint”。",
"agent_workflow_checkpoint（run_id,node_name,state_json,version）；WorkflowRepository.saveCheckpoint/loadState；agent_collab_run.plan_json/trace_json（旧）",
),
(
"Q21【表设计】V57 四张表分别干什么？",
"数据建模、方案落地、表职责",
"逐表说职责 → 关键字段/索引 → 当前校验状态",
"V57 是加法迁移，四张表：agent_workflow_run 存一次工作流运行（消息、status、current_node、iterations、plan/state/result/trace、version、时间）；agent_workflow_checkpoint 存每个节点后的状态快照，按 run_id+version 唯一；agent_workflow_node_run 存节点级执行记录（node_name、attempt、status、起止、duration、error）；agent_workflow_human_task 是 Phase5 人工介入的任务表，记录原因、请求/响应、审批人、超时。索引按 runId 查询、状态扫描和用户时间。",
"1. 为什么要 node_run 表？\n2. version 字段做什么？\n3. 迁移会不会锁表？",
"追问1：为了节点级可观测/排障，知道哪个节点慢、失败、重试。\n追问2：主要给 run 做 CAS 和 checkpoint 版本控制，防止并发更新。\n追问3：V57 只是 CREATE TABLE IF NOT EXISTS，小表新表，不修改旧表；上线前会在测试库跑重复执行和 Flyway。",
"不要说“已经在线上所有环境执行 V57”“这四张表都开始用起来了”（Step3/5部分还没接线）。",
"V57__agent_workflow_state.sql；四个实体 com.sky.ai.workflow.entity；4 个 mapper/XML；临时库 sky_v57_check 验证通过",
),
(
"Q22【持久化】节点 checkpoint 的状态怎么序列化？都存什么？",
"状态设计、序列化、边界控制",
"WorkflowState 字段 → Jackson → 大小控制",
"状态用 WorkflowState 对象承载：userId、storeId、message、conversationId、runId、traceId、plan、roles 在 metadata、agents 结果、answer、status、degraded、success/failedCount、attempts、needHuman、humanTaskId、error、metadata（迭代次数、校验结果等）。WorkflowRepository 用 ObjectMapper 序列化/反序列化，序列化失败会报错，不让脏状态静默通过。状态里不放 Context/HTTP 对象和密钥；大工具输出做摘要，避免 state_json 过大。",
"1. 为什么不直接存整个数据库对象？\n2. 反序列化失败怎么办？\n3. 状态大小怎么控制？",
"追问1：只存恢复和审计需要的字段，避免耦合内部类版本。\n追问2：抛 IllegalStateException/标记失败，不允许带着坏状态继续执行。\n追问3：摘要+限制字段大小，后续加 TTL、归档和监控。",
"不要说“把整个会话/数据库都塞进 state”“序列化不会出错”“敏感 token 也存里面”。",
"WorkflowState；WorkflowRepository.serializeState/deserializeState；WorkflowRepositoryTest 7 个（含 round-trip、空消息拒绝等）",
),
(
"Q23【恢复】进程重启后怎么从中间节点续跑？已成功的节点会重跑吗？",
"断点恢复、节点状态、幂等执行",
"loadState → 找最近 checkpoint → 从该节点继续 → 节点标记已完成",
"设计是：resume 时先用 WorkflowRepository.loadState(runId) 取最新 checkpoint 的 state_json；没有 checkpoint 才退回 run.state_json。状态里记录当前节点和已完成结果，重新构建图后只执行未完成的后续节点，已成功节点读取已有结果不重复调 LLM/工具。注意：目前 Step1/2 已经把表和 Repository 准备好了，Step3 正在把节点执行和 checkpoint 保存接起来，所以这套恢复能力还没有在线上宣称可用。",
"1. 怎么知道哪些节点完成了？\n2. 恢复后工具会不会重复调用？\n3. 重复 resume 会不会跑两遍？",
"追问1：每个节点 checkpoint 版本、node_run 记录和 state 中结果共同判断。\n追问2：工具是只读的，重复调用可接受也要尽量避免；写操作不在这里直接做。\n追问3：下一步用 CAS 状态迁移保证只有一个 resume 能拿到执行权，其他返回当前状态/已有结果。",
"不要说“现在已经可以重启续跑”“不会重复调用”“checkpoint 已经接好了”。",
"loadState；WorkflowRepository；Step3 包装器计划；Step4 resume API 计划；V57 checkpoint 表",
),
(
"Q24【并发恢复】重复或并发 resume 怎么防重？CAS 怎么做？",
"并发控制、幂等、状态机",
"状态条件更新 → 只有一个赢家 → 幂等返回 → 唯一约束",
"resume 接口不能谁点都能重跑。做法是用 `casStatus(runId, expectStatus, newStatus, error)` 做条件更新：比如只有 PAUSED_HUMAN 状态才能改成 RUNNING，update 影响行数=1 的那个请求才继续执行；其他重复请求看到 RUNNING/SUCCEEDED 就返回当前状态或已有结果。checkpoint 用 run_id+version 唯一，节点执行用 runId 串起来，防止重复写入。这个能力 Step4 会做接口和并发测试，现在 Repository 层的 CAS 方法已实现并测过。",
"1. 如果不做 CAS 会怎样？\n2. 两个请求同时看到 PAUSED_HUMAN 怎么办？\n3. 幂等和锁什么区别？",
"追问1：两个执行器同时跑同一个 run，重复调用 LLM、重复写结果。\n追问2：数据库条件 update 是原子的，只有一个影响行数1，另一个失败后查状态返回。\n追问3：CAS解决状态唯一迁移，幂等是同一请求重复提交只产生一次效果，两者一起用。",
"不要说“用了 Redis 分布式锁所以肯定没问题”“高并发也没问题”。",
"WorkflowRepository.casStatus；AgentWorkflowRunMapper.casStatus；测试 CAS fail/success；Step4 计划",
),
(
"Q25【故障语义】checkpoint 写失败怎么办？会不会出现表面成功？",
"故障语义、数据一致性、防御式设计",
"默认 fail-safe → 中止/标记失败 → 可配置继续 → 日志/告警",
"不能让 checkpoint 写失败但结果还好像成功。默认策略是 checkpoint 失败就中止当前流程，标记 FAILED/抛异常，进入统一错误处理，不让用户看到成功结果；只有显式配置允许继续时才记录警告并继续，这种情况作为降级观测。实现时还会记录节点状态、错误信息，避免后续 resume 读到坏状态。原则是宁可明确失败，也不制造假成功。",
"1. 如果配置成继续会怎样？\n2. 怎么发现写失败？\n3. 写失败会不会已经产生副作用？",
"追问1：只在测试/调试或明确接受风险时开，日志必须有 warning 和告警。\n追问2：node_run 记失败、run 记 error、日志和监控能看到。\n追问3：当前专家工具只读，没写副作用；写操作本来就不由 AI 直接执行。",
"不要说“写失败忽略就行”“用户不会发现”“保证零故障”。",
"设计约束 continue-on-checkpoint-fail 默认 false；WorkflowProperties（后续补配置）；WorkflowRepository 序列化异常、finishRun(error)",
),
(
"Q26【人工介入】HITL human_gate 怎么设计？和现有审批队列什么关系？",
"人机协同、暂停/恢复、系统复用",
"为什么暂停 → 任务表 → 审批回调 → resume → 超时；复用现有审批模型",
"human_gate 是给高风险动作和模型不确定场景用的：图运行到该节点时创建 agent_workflow_human_task，记录原因、请求内容和超时，run 状态置 PAUSED_HUMAN，等人工审批或补充信息后再 resume。审批结果写 response_json，通过 CAS 恢复执行；超时就关闭/失败并保留客服入口。现有 agent_run/agent_approval 是写操作审批队列，Phase5 会复用其模型和权限，但工作流暂停状态要单独记录，因为还需要保留整个 State 继续跑。",
"1. 哪些情况需要 HITL？\n2. 人工不处理一直挂着怎么办？\n3. 现在实现了吗？",
"追问1：高风险写操作、越权/低置信、需要补充信息、跨系统确认等。\n追问2：expires_at 加超时任务，自动关闭或降级，不能永久卡住。\n追问3：Phase5 才做，当前 HumanGateNode 只是占位分支，没有落库和接审批。",
"不要说“已经实现完整人工审批暂停恢复”“所有高风险都有人审过了”。",
"agent_workflow_human_task 表；HumanGateNode 当前仅占位；AgentApproval/agent_run；设计文档 Phase5",
),
(
"Q27【可观测】节点级可观测怎么设计？一个失败请求怎么查？",
"运维排障、日志/指标/链路、工程成熟度",
"runId/traceId → node_run → 日志 → 指标/告警 → 页面",
"每个工作流有 runId 和 traceId，每个节点执行落 agent_workflow_node_run：节点名、attempt、开始/结束时间、耗时、状态、错误；运行记录里还有 current_node、iterations、plan/result/status。排障时先用 runId 查 run 和 node timeline，定位卡在哪个节点、重试几次、失败原因；再查日志和专家 trace。更后面的 Phase6 会把这套接到 ops 页面和指标/告警，目前是表/Repository 和部分日志基础。",
"1. 日志和数据库哪个更可信？\n2. 一个专家超时怎么定位？\n3. 敏感信息怎么脱敏？",
"追问1：数据库是结构化事实，日志给细节；排障优先看 run/node_run，再看日志。\n追问2：node_run 里看到 expert 节点失败/TIMEOUT，trace 里看哪个专家 attempt 和错误。\n追问3：日志只留必要 ID/错误类型，不打印密钥、完整手机号等。",
"不要说“已经有完整监控大盘/告警系统”“日志里什么都能看到”“绝对不会丢数据”。",
"agent_workflow_node_run；WorkflowRepository.startNodeRun/finishNodeRun；traceId；Phase6 ops 页面计划",
),
(
"Q28【发布灰度】上线怎么灰度和回滚？为什么不直接全量切换？",
"发布策略、可回退、风险控制",
"安全默认 → shadow 只观察 → 小流量 → 指标门禁 → 回滚",
"新引擎有图编排、状态序列化和新表，风险比普通改字段大。我会先默认 engine=custom，graph 通过配置开启；上线前跑 225 题回归和单元测试；用 shadow 只记录差异、不影响用户答案，观察成功率、延迟、降级率、异常；然后小流量灰度，达标再扩大。回滚就是把 engine 改回 custom，旧代码和旧接口都保留，V57 是加法表不会破坏旧链路。",
"1. shadow 会增加成本吗？\n2. 回滚需要回滚数据库吗？\n3. 看什么指标决定灰度？",
"追问1：会，所以只在小流量/短时间做影子对比，控制 token 成本。\n追问2：V57 只新增表和字段，不改旧表；回滚应用即可，旧数据不受影响。\n追问3：成功率、错误率、降级率、P95 延迟、225 题通过率、guard 违规数。",
"不要说“shadow 已经上线”“零风险”“回滚只是改配置，不需要测试”。",
"WorkflowProperties.engine/shadow；Phase7 灰度计划；V57 additive migration；225 题回归记录",
),
(
"Q29【测试】StateGraph/多 Agent 工作流怎么测试？测哪些层？",
"测试金字塔、Mock、集成测试、故障注入",
"单测 → 图/接口 → 故障注入 → 回归 → 灰度；按层说",
"分几层：单测用 Mockito mock LLM/MultiAgentService/AnswerVerifier，测编排逻辑、状态传递、ToolGuard 白名单、配置装配、Repository 的 checkpoint/恢复；接口层面在 8082 用新 jar 跑真实登录和 /user/agent/collab，检查返回 9 字段、状态和日志；故障注入模拟专家超时/失败、图异常回退；再做 225 题 acceptance/regression 回归。现在 Phase0-3 相关的 25 个测试和 Phase4 Repository 7 个测试都通过，但 Step3 checkpoint/Step4 resume/Phase5 HITL 的完整集成测试还没有做完，我不会说‘全部测完’。",
"1. 为什么单测要 mock LLM？\n2. 图测试能直接跑吗？\n3. 你怎么知道 WARN 不是失败？",
"追问1：单测要稳定快速，mock 掉外部模型和数据库，验证我自己的逻辑。\n追问2：会，GraphMultiAgentOrchestratorTest 3 个就 mock 外部依赖跑图；真实环境还要集成测试。\n追问3：看断言、测试汇总和退出码，测试里故意触发降级/拒绝的 WARN 是预期路径，绿色的‘测试已通过/退出码0’才是结果。",
"不要说“所有场景都自动化覆盖了”“测试全绿就保证线上不出问题”。",
"测试类：WorkflowOrchestratorTest 4、WorkflowEngineConfigurationTest 3、WorkflowToolGuardTest 10、MultiAgentServiceTest 5、GraphMultiAgentOrchestratorTest 3、WorkflowRepositoryTest 7；脚本 logs/phase*",
),
(
"Q30【评测】225 题评测和 Graph 专项测试、P95 延迟怎么安排？",
"评测方法、指标口径、可复现性",
"基线 → 回归/验收/专项 → 延迟指标 → 边界",
"项目现有 225 题：regression 200、acceptance 24、online 1；最新基线是回归 200/200、验收 24/24、在线 1/1。升级后我重点看三件事：一不能变差（回归/验收集全跑），二 Graph 特有路径加专项用例（空计划、并行失败、超时、状态恢复、human_gate、回退 custom），三延迟看 P95 对比基线，目标不超过基线+20%。目前验收/回归在 graph 试点上复测都 100%，但 Graph 专项/P95 正式报告还要按 Step5 和 Phase7 做，不能把 24 条验收说成通用能力或把 10/20 并发叫压测。",
"1. 225 题是谁出的？\n2. 100% 说明什么？\n3. P95 基线怎么测？",
"追问1：自建分层评测集，验收是核心场景，回归防退化；不是第三方权威题库，会有同源偏差。\n追问2：只说明这批题没退化，不代表产品通用能力；还要看失败用例、边界和人工抽检。\n追问3：用固定环境、相同输入多次采样，统计 P95 和 error rate；当前还没正式压测基线，只做过冒烟耗时对比。",
"不要说“225 题代表全部能力/行业标准”“100% 表示没有 bug”“10 并发测试等于高并发压测”。",
"EV 记录：logs/eval_new_acceptance.json、eval_new_regression.json；评测入口 /admin/ai/ops/eval/run?split=；验收24/回归200/在线1；P95 目标 baseline+20% 为设计目标",
),
(
"Q31【架构取舍】为什么不用微服务/MQ/Seata 直接重做这套，而是上状态图？",
"架构判断、避免过度设计、微服务与传统中间件理解",
"问题本质 → 成本对比 → 当前选择 → 什么时候再拆",
"这次的核心问题是单体内多 Agent 编排不可恢复/不可控，不是吞吐或团队协作规模问题；拆微服务、上 MQ/Seata 会引入分布式事务、链路追踪、部署运维的新复杂度。当前在单体里把编排层状态化、接口化、可开关，成本低、收益直接。MQ 以后用在异步通知/Outbox，微服务等 AI 服务需要独立扩缩容或团队边界清楚时再拆，避免为了架构而架构。",
"1. 状态图不也是加复杂度吗？\n2. 微服务不是更先进吗？\n3. 如果以后要拆 AI 服务怎么准备？",
"追问1：复杂度有，但局限在一个接口和一个新表集，feature flag 可关闭，风险可控。\n追问2：架构要匹配业务规模，当前单体+清晰模块边界更合适。\n追问3：现在已经有 MultiAgentOrchestrator 接口和 engine 抽象，Future 可以把 AI 编排独立进程，跨服务用 API/事件，工具调用保留鉴权。",
"不要说“微服务很落后”“永远不需要微服务”“我这已经是分布式了”。",
"单体架构、MultiAgentOrchestrator 接口、engine 开关；设计文档的取舍章节；outbox_event 未启用",
),
(
"Q32【风险】这次升级最大的风险是什么？怎么缓解？",
"风险意识、优先级、落地经验",
"列前三风险 → 各自缓解 → 底线",
"三个：第一是框架版本兼容和第三方 API 坑，靠 PoC + 版本锁定 + 回退 custom；第二是跨节点状态和恢复做错导致重复/丢失，靠有限状态、CAS、单测和集成测试；第三是范围膨胀，把 HITL/可观测/微服务一起做，时间和质量失控，所以我按 Phase0→Phase7 分步，每步有验收门禁，先工具安全与可观测再做持久化/人工。",
"1. 如果时间不够先保哪部分？\n2. 出问题怎么定位？\n3. 为什么先做 ToolGuard？",
"追问1：保 Phase1 接口兼容、Phase2 工具隔离、默认 custom 可回退；其余可分期。\n追问2：runId/trace 定位节点，看 fallback/guard 日志和 225 题回归。\n追问3：工具权越小风险越早暴露、改动比较局部、对现有业务影响可控。",
"不要说“没有风险”“已经全部规避”“我这个方案绝对最优”。",
"Phase0-7 顺序；ToolGuard audit→enforce；回退 custom；测试/评测门禁；设计文档风险章节",
),
(
"Q33【诚实边界】现在到底做到哪一步了？哪些已完成、哪些还没做？",
"真实进度、不虚报、面试可信度",
"按 Phase 列完成项 → 明确未完成/未验证",
"当前在 feature/agent-workflow-upgrade 本地分支：Phase0 PoC 完成（commit 5d23cb0），Phase1 接口抽象与 custom 适配（commit 6f32e61），Phase2 工具白名单与 ToolGuard（commit 3e788fc），Phase3 图编排试点（commit ba951dc）并验证 25 个测试、8082 冒烟和回归；Phase4 Step1 V57 表/实体/Mapper 和 Step2 WorkflowRepository+7 测试已完成，但 Step3 节点接 checkpoint 正在做，Step4 resume 接口、Step5 测试报告、Phase5 HITL、Phase6 可观测、Phase7 灰度还没做。默认 engine 仍是 custom，分支未推送，V57 还没在业务库跑，只做了临时库验证。",
"1. 那我现在能说 Graph 上线了吗？\n2. 这些代码在哪？\n3. 为什么没提交/推送？",
"追问1：不能，现在是代码和试点验证阶段，默认仍 custom。\n追问2：仓库 feature/agent-workflow-upgrade 分支和 docs/reports 文档；单测路径在 sky-server/src/test/java/com/sky/ai/workflow。\n追问3：按阶段最终确认后再统一提交；本地工作区有改动，避免未验证就推远端。",
"不要说“全部完成/已上线/已提交到 main”“HITL 已经做了”“默认就是 graph”。",
"分支 feature/agent-workflow-upgrade；提交 5d23cb0/6f32e61/3e788fc/ba951dc；Phase4 Step1/2完成、Step3进行中；V57 临时库验证；默认 engine=custom",
),
(
"Q34【亮点】用 30 秒讲清这次升级的亮点？",
"总结表达、抓住重点、面试开场",
"一句话定位 → 四个能力 → 验证/边界",
"这次不是换一个大模型，而是把原来写死的多 Agent 编排升级成受控的状态图工作流：用 SAA Graph 管流程，用 ToolGuard 管角色和工具权限，用 V57+WorkflowRepository 预留节点级 checkpoint/resume，用 human_gate 和 node_run 预留人工介入与排障；同时保留 custom 引擎、旧接口和回退开关。目前 Phase0-3 和 Phase4 前两步已跑通、32 个相关测试通过；checkpoint 接线、resume、HITL 还在计划中，不夸大成生产系统。",
"1. 你个人最大的贡献？\n2. 为什么值得花时间做这个？\n3. 最难的 bug 是哪个？",
"追问1：架构拆分、工具权限、Graph 试点、状态持久化建模和分步验收都是我做的，LLM 只用来辅助查资料和 code review。\n追问2：把一个难维护、不能恢复的复杂编排变成工程化可验证、可审计的流程。\n追问3：是工具白名单与上下文缺失的边界问题，我先用 audit 日志暴露、修规则再切 enforce，没有拍脑袋直接拒绝。",
"不要说“我做了分布式高并发系统”“我一个人完成了微服务化”“我实现了全自动 AI Agent”。",
"4 个能力：StateGraph/ToolGuard/checkpoint/human_gate+node_run；文档 docs/reports/多Agent工作流升级-设计需求与实施步骤说明书.docx；测试和 Phase 状态",
),
(
"Q35【轻重缓急】如果领导只给你 2–3 天，先做什么、怎么汇报？",
"优先级、MVP、项目管理",
"先跑通最小闭环 → 可控可回退 → 不做大而全",
"我优先做 Phase0 兼容性 PoC 和 Phase1 接口抽象/Phase2 工具隔离，因为改动边界小、风险低、能立刻让专家工具权限可控，而且保留默认 custom 不影响业务；随后用 8082 冒烟 + 现有单测 + 225 题回归验证。checkpoint、HITL、可观测、灰度可以排在后面单独做，每步完工向您汇报结果、风险、是否继续。",
"1. 为什么不是先做状态图？\n2. 两天能验收什么？\n3. 怎么控制范围？",
"追问1：状态图依赖版本兼容和工具隔离，先做基础层成功率更高，图只是编排外壳。\n追问2：能验收接口兼容、默认 custom 可回退、专家工具按角色限制、单测和冒烟通过。\n追问3：每项有明确验收和 feature flag，不把二期功能塞进第一天。",
"不要说“两天全做完”“所有功能都上线”“可以先忽略测试”。",
"Phase0-2 优先；feature flag；8082 冒烟；225 回归；分步汇报",
),
(
"Q36【回答质疑】面试官说“这不就是把 if-else 画成图吗？”怎么答？",
"被质疑时的心态、本质理解、沟通",
"承认表面形式 → 指出真正解决的问题 → 说明边界",
"表面看是流程画图，但 if-else 只解决分支。我这里还要解决节点执行后的状态持久化、进程重启恢复、多个专家并行结果合并、超时/重试/降级、人工审批暂停后再继续、角色工具权限的服务端校验、节点级可观测和开关回退。这些都不是画图能免费获得的，需要状态模型、表、CAS、guard、评测和灰度配套。如果只是一个简单直线流程，我也不会上图框架，默认还是 custom。",
"1. 那是不是过度设计？\n2. 你怎么证明不是图框架自带能力？\n3. 有没有更简单的方案？",
"追问1：当前默认 custom，只有满足复杂跨域/恢复/人工场景才走 graph，所以不是强制全量使用。\n追问2：工具拦截和持久化是我们自己写的，图只负责编排；测试和表也证明了。\n追问3：有，纯 if-else/custom 可以继续用，但无法在不重跑的情况下恢复，也不能节点级暂停；按需求取舍。",
"不要说“不是，这是很高级的东西”“说了你也不懂”“全靠 SAA Graph 自动完成”。",
"StateGraph/OverAllState/checkpoint/KeyStrategy；ToolGuard；WorkflowRepository；compensation/rollback；保留 custom",
),
(
"Q37【多租户】专家调用工具时怎么保证不越权查别的商户/门店数据？",
"数据安全、多租户隔离、服务端防线",
"身份来源 → State/toolContext → ToolGuard → 查询过滤 → 写操作边界",
"用户 JWT 解析出 userId（以及可用的 storeId）后放进 BaseContext；工作流 State 和工具调用 ToolContext 都显式携带 userId/storeId；ToolGuard 校验上下文和工具参数的门店、角色白名单；当前工具是按 userId 查自己的订单/购物车或查公开菜单门店，不能写库；商家管理端另有 DataScopeService 按平台/商户/门店过滤数据。AI 工具不会直接拿到用户输入的任意 userId 去查别的用户数据。",
"1. 用户能不能自己在聊天里指定别的 userId？\n2. storeId 是前端传的还是服务端解析的？\n3. AI 能不能调用后台报表接口？",
"追问1：不能，当前 userId 来自 JWT/BaseContext，不采信自然语言里的身份；工具只接受自己的上下文。\n追问2：当前上下文优先来自拦截器/JWT，部分入口允许显式 storeId 但有权限边界，工具只读。\n追问3：不能，AI 工具白名单只有 8 个只读点餐工具；管理端接口另有权限和 DataScope。",
"不要说“模型会自己遵守权限”“所有接口都绝对隔离”“已经做过第三方安全审计”。",
"BaseContext/DataScopeService；SpringAiTools 8 个只读工具；ToolGuard；JwtTokenAdminInterceptor/用户/骑手 token；现有 DataScope 测试",
),
(
"Q38【定位】你们这是“自主 Agent”吗？怎么避免宣传过头？",
"AI 概念边界、诚实、工程成熟度",
"受控编排 vs 自主 Agent → 固定角色 → 边界清单",
"我会明确说这是“受控多专家编排”，不是自主 Agent。Planner 只能从固定角色里选，角色只能调白名单里的只读工具，下一步走哪条边由代码判断，写操作不执行而是提示/审批，输出还要过校验；模型的作用是理解和生成，不是无限自主规划。它的边界也很清楚：支付是模拟的、WebSocket 单实例内存、部分能力还在 Phase4/5/6 计划，不会为了面试包装成生产级自治系统。",
"1. 那你们的多 Agent 有什么价值？\n2. 以后会做自主 Agent 吗？\n3. 怎么防止模型幻觉？",
"追问1：在复杂跨域请求里拆分问题、并行获取事实、可控汇总，比一个模型硬答更可验证。\n追问2：先把受控编排、工具隔离和评测做好，再考虑更开放的规划；当前不追求自主。\n追问3：工具返回事实、RAG 引用校验、AnswerVerifier/AnswerSanitizer、有限重试和人工兜底。",
"不要说“模型自己规划执行、全自动完成订单”“多 Agent 会自主协作/自主退款”“已经达到生产级”。",
"受控多专家编排；AgentRouter 规则优先+LLM兜底；工具只读；写操作审批；AnswerVerifier/Sanitizer；Phase5/6 计划边界",
),
]

FACT_ROWS = [
    ("项目定位", "真香外卖：四端（用户 H5、商家端、平台端、骑手端）+ Spring Boot 单体后端；AI 点餐管家、商家 AI 参谋、RAG、评测、人工客服。"),
    ("本次升级目标", "把 MultiAgentService 里写死的 Supervisor-Specialist 编排升级为可声明、可恢复、可审计的状态图工作流；不重写工具/RAG/评测。"),
    ("当前分支", "feature/agent-workflow-upgrade（本地分支，未推远端）。"),
    ("已完成提交", "Phase0 5d23cb0；Phase1 6f32e61；Phase2 3e788fc；Phase3 ba951dc。Phase4 Step1/2 已实现并验证，当前工作区未提交。"),
    ("当前默认配置", "sky.ai.workflow.engine=custom（默认）；shadow=false；max-iterations=2；application.yml tool-guard-mode=enforce（属性默认 audit）。"),
    ("Phase 0", "SAA Graph 1.1.2.2 + Spring Boot 3.5.15 + Spring AI 1.1.8 独立 PoC 通过（并行/条件/reducer/中断恢复）；官方对齐表版本较旧，接入后仍需复验；兜底自研轻量引擎 B。"),
    ("Phase 1", "MultiAgentOrchestrator 接口、WorkflowState/WorkflowResult/WorkflowProperties、Custom/Graph 实现、WorkflowEngineConfiguration、WorkflowHandler/AgentCollabController/AiServiceImpl 改依赖接口；测试 12 通过；8082 冒烟与 225 题回归通过。"),
    ("Phase 2", "WorkflowToolGuard：角色白名单、storeId/参数校验、audit/enforce；SpringAiAgent 按角色 ToolCallbacks；SpringAiTools 8 工具接入 guard；ToolRegistry 接入；测试 22 通过；audit 发现 16 条越权/缺上下文日志→修规则→enforce 0 条，评测 24/24、200/200 通过。"),
    ("Phase 3", "GraphMultiAgentOrchestrator + LoadState/Plan/Expert/Compose/Validate/HumanGate/End 节点 + NodeValues；SAA Graph 依赖加入 pom；maxIterations=2；graph 8082 冒烟、路由、25 测试、评测 24/24、200/200 通过。当前图里 ExpertNode 内部复用 runParallelSpecialists，并行不拆独立图节点。"),
    ("Phase 4 Step1", "V57 四表：agent_workflow_run / checkpoint / node_run / human_task；四实体与 Mapper/XML；编译通过；临时 MySQL 库 sky_v57_check 执行 DDL 后删除。业务库尚未执行 V57。"),
    ("Phase 4 Step2", "WorkflowRepository（创建/读取 run、checkpoint 版本化、loadState、node_run 起止、finishRun、casStatus、Jackson 序列化）+ WorkflowRepositoryTest 7 通过；Mapper updateProgress 用 coalesce 防止清空 current_node。"),
    ("Phase 4 Step3", "当前正在做：把节点执行与 checkpoint 保存接起来，计划包装器在节点成功后保存 state_json、起止 node_run；已读现有节点与 SAA AsyncNodeAction/OverAllState API，尚未改代码。"),
    ("Phase 5-7 计划", "Phase5 human_gate + 任务表 + 暂停/审批/resume；Phase6 node_run 可观测 + ops 时间线；Phase7 225题/shadow/灰度/回滚。当前 HumanGateNode 仅占位、shadow 为配置预留。"),
    ("测试与评测", "当前相关工作流单测约 32 个通过（Phase3 相关 25 + Repository 7）；225 题分层评测：regression 200、acceptance 24、online 1；最新全部 100%。Graph 试点复测 acceptance 24/24、regression 200/200；P95 压测基线尚未正式完成。"),
    ("重要边界", "支付是模拟支付；MySQL 外置 VM；WebSocket 单实例内存；定时任务单实例；没有引入微服务/MQ/Seata；225 题是自建评测集，不是第三方权威；测试日志中的 WARN 多为故意触发的拒绝/降级路径。"),
    ("关键文件", "sky-take-out/sky-server/src/main/java/com/sky/ai/workflow/（接口/状态/配置/Repository/entity/mapper/graph）；V57__agent_workflow_state.sql；application.yml；scripts/phase3-self-test.ps1；docs/reports/多Agent工作流升级-*.docx/pdf。"),
]

USAGE_ROWS = [
    ("这份表怎么用", "先遮住“我的回答模板”和“追问回答模板”，只看“面试题+考察点”，自己用 30~60 秒开口说；说完再看参考答案，最后对照“绝对不要说”和“技术外延/模板”补齐事实与边界。"),
    ("颜色约定", "绿色表头是主问题；浅绿列为我的回答模板、浅蓝列为追问回答、浅红列为绝对不要说；每行独立可检索/筛选。"),
    ("回答公式", "先给结论 → 再讲做法/链路（1~3 句）→ 给项目和代码里的例子/数字 → 最后主动补一句边界。面试官要的是“你做过、你验证过、你知道哪里没做”，不是背名词。"),
    ("不能说的三原则", "①不把规划说成已上线；②不把自建评测说成第三方权威/通用能力；③不把受控多专家编排说成多 Agent 自主协作或生产级高并发系统。"),
    ("当前状态口径", "截至 2027-01-02：Phase0/1/2/3 完成并提交；Phase4 Step1/2 完成但工作区未提交；Phase4 Step3（节点接 checkpoint）正在进行；Phase5-7 未做；默认 engine=custom；本地分支未推送。"),
    ("一轮怎么练最有效", "第一遍每题只看问题口述；第二遍对着“考察点/回答思路”查漏；第三遍专练追问回答；最后随机抽 10 题让朋友按“为什么做—怎么做—怎么验证—边界”打断追问。"),
]

wb = Workbook()
ws = wb.active
ws.title = "面试题库"

GREEN = "0F5C45"
DARK = "15332B"
MINT = "EFF8F2"
BLUE = "EEF5FC"
RED = "FCEDEE"
ZEBRA = "F7FAF8"
BORDER_CLR = "D6E4DC"
TEXT = "1F2D27"

thin = Side(style="thin", color=BORDER_CLR)
border = Border(left=thin, right=thin, top=thin, bottom=thin)
header_fill = PatternFill("solid", fgColor=GREEN)
header_font = Font(name="微软雅黑", size=11, bold=True, color="FFFFFF")
body_font = Font(name="微软雅黑", size=9.5, color=TEXT)
q_font = Font(name="微软雅黑", size=10, bold=True, color=DARK)

col_fills = {
    1: PatternFill("solid", fgColor="FFFFFF"),
    2: PatternFill("solid", fgColor=ZEBRA),
    3: PatternFill("solid", fgColor="FFFFFF"),
    4: PatternFill("solid", fgColor=MINT),
    5: PatternFill("solid", fgColor=ZEBRA),
    6: PatternFill("solid", fgColor=BLUE),
    7: PatternFill("solid", fgColor=RED),
    8: PatternFill("solid", fgColor="FFFFFF"),
}

ws.append(HEADERS)
for c in range(1, len(HEADERS) + 1):
    cell = ws.cell(row=1, column=c)
    cell.fill = header_fill
    cell.font = header_font
    cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
    cell.border = border
ws.row_dimensions[1].height = 34

widths = {1: 36, 2: 19, 3: 30, 4: 56, 5: 32, 6: 56, 7: 34, 8: 44}
for r_idx, row in enumerate(ROWS, start=2):
    ws.append(list(row))
    for c in range(1, len(HEADERS) + 1):
        cell = ws.cell(row=r_idx, column=c)
        cell.font = q_font if c == 1 else body_font
        cell.alignment = Alignment(horizontal="left", vertical="top", wrap_text=True)
        cell.border = border
        cell.fill = col_fills[c]
    lines = []
    for c in range(1, 9):
        txt = str(row[c - 1])
        n = 0
        for seg in txt.split("\n"):
            units = sum(2 if ord(ch) > 127 else 1 for ch in seg)
            n += max(1, (units + widths[c] - 1) // widths[c])
        lines.append(n)
    ws.row_dimensions[r_idx].height = min(409, max(72, max(lines) * 15 + 10))

for col_idx, w in widths.items():
    from openpyxl.utils import get_column_letter
    ws.column_dimensions[get_column_letter(col_idx)].width = w

ws.freeze_panes = "A2"
ws.auto_filter.ref = f"A1:H{len(ROWS)+1}"
ws.sheet_view.showGridLines = False
ws.page_setup.orientation = "landscape"
ws.page_setup.fitToWidth = 1
ws.page_setup.fitToHeight = 0
ws.sheet_properties.pageSetUpPr.fitToPage = True

# 使用说明
ws2 = wb.create_sheet("使用说明")
ws2.sheet_view.showGridLines = False
ws2["A1"] = "Agent 工作流升级面试题库｜使用说明"
ws2["A1"].font = Font(name="微软雅黑", size=16, bold=True, color=GREEN)
ws2.merge_cells("A1:B1")
ws2.row_dimensions[1].height = 30
ws2["A2"] = "主题：多 Agent 状态图编排升级（Phase0–Phase7 设计 + 当前已实现部分）"
ws2["A2"].font = Font(name="微软雅黑", size=10, color="5A6D63")
ws2.merge_cells("A2:B2")
ws2.append(["项目", "内容"])
row_header = ws2.max_row
for c in (1, 2):
    cell = ws2.cell(row=row_header, column=c)
    cell.fill = header_fill
    cell.font = header_font
    cell.alignment = Alignment(horizontal="center", vertical="center")
    cell.border = border
ws2.row_dimensions[row_header].height = 26
for a, b in USAGE_ROWS:
    ws2.append([a, b])
    r = ws2.max_row
    for c in (1, 2):
        cell = ws2.cell(row=r, column=c)
        cell.font = q_font if c == 1 else body_font
        cell.alignment = Alignment(vertical="top", wrap_text=True)
        cell.border = border
        cell.fill = PatternFill("solid", fgColor=MINT if c == 1 else "FFFFFF")
    ws2.row_dimensions[r].height = max(28, min(120, (len(str(b)) // 48 + 1) * 16 + 8))
ws2.column_dimensions["A"].width = 24
ws2.column_dimensions["B"].width = 105

# 项目事实卡
ws3 = wb.create_sheet("项目事实卡")
ws3.sheet_view.showGridLines = False
ws3["A1"] = "项目事实卡｜面试前 3 分钟过一遍"
ws3["A1"].font = Font(name="微软雅黑", size=16, bold=True, color=GREEN)
ws3.merge_cells("A1:B1")
ws3.row_dimensions[1].height = 30
ws3.append(["主题", "事实/口径"])
r = ws3.max_row
for c in (1, 2):
    cell = ws3.cell(row=r, column=c)
    cell.fill = header_fill
    cell.font = header_font
    cell.alignment = Alignment(horizontal="center", vertical="center")
    cell.border = border
for a, b in FACT_ROWS:
    ws3.append([a, b])
    r = ws3.max_row
    for c in (1, 2):
        cell = ws3.cell(row=r, column=c)
        cell.font = q_font if c == 1 else body_font
        cell.alignment = Alignment(vertical="top", wrap_text=True)
        cell.border = border
        cell.fill = PatternFill("solid", fgColor=MINT if c == 1 else "FFFFFF")
    ws3.row_dimensions[r].height = max(30, min(130, (len(str(b)) // 60 + 1) * 16 + 8))
ws3.column_dimensions["A"].width = 24
ws3.column_dimensions["B"].width = 125

wb.save(OUT)
print("SAVED", OUT, "rows=", len(ROWS), "cols=", len(HEADERS))
