# -*- coding: utf-8 -*-
from pathlib import Path
from docx.enum.text import WD_ALIGN_PARAGRAPH
from wf_doc_common import *

OUT_DOC = Path(r"D:\ai_delivery_platform\docs\reports\多Agent工作流升级-通俗技术说明书.docx")
ASSETS = Path(r"D:\ai_delivery_platform\docs\reports\assets\agent_workflow")


def build():
    doc = init_document()
    add_page_number_footer(doc, "真香外卖 · 多 Agent 工作流升级说明书（通俗版）")
    add_cover(
        doc,
        "PLAIN LANGUAGE GUIDE · 2026",
        ["多 Agent 工作流升级", "通俗技术说明书"],
        "把五个不足、对应技术、项目例子一次讲成大白话",
        [
            ("适合对象", "零基础同学、项目维护者、准备面试/汇报的人"),
            ("一句话目标", "能讲清楚“多 Agent 工作流现在什么问题、用什么技术修、修完长什么样”"),
            ("配套文档", "《多Agent工作流升级-设计需求与实施步骤说明书》（给开发照着做的详细版）"),
            ("项目基线", "真香外卖 · 多商户 AI 外卖平台；Spring Boot 单体 + Spring AI；Flyway V56；2026-12-31"),
            ("读完你会", "① 看懂图/节点/边/检查点/HITL 这些词；② 知道五项改造各用什么技术；③ 能在面试里用自己的话讲清楚"),
        ],
        "这份文档不求公式和术语堆砌；每个概念都会配“餐厅比喻 → 技术词 → 我们项目里怎么用 → 例子”。",
        "真香外卖 · 多 Agent 工作流升级 · 通俗版",
    )

    add_h1(doc, "0. 先给你三句话")
    add_callout(doc, "如果只记三句", [
        "**第一句：工具和 RAG 解决“查”，多 Agent 解决“想清楚再回答”**。查订单、查菜单是工具；查规则、查资料是 RAG；遇到需要同时看订单、退款规则、活动限制，还要综合成一句话的情况，才需要多 Agent 工作流。",
        "**第二句：现在的多 Agent 是“有分工，但没有骨架”**。四个专家（订单/退款/菜单/催单）确实在干活，但流程写死在代码里、不能中途存档、不能停下来等人工、每个专家手里还拿着同一串所有工具钥匙。",
        "**第三句：这次升级不是重写，是“换骨架、加护栏、加存档、加黑匣子”**。保留现有工具、知识库、评测和权限；按顺序一项一项上，每一步都能切回老办法。",
    ])
    add_para(doc, "你可以把下面的表当作“目录答案”：", size=9.6, color=GRAY)
    add_table(doc, ["你可能问的问题", "一句话回答"], [
        ("多 Agent 工作流到底解决什么？", "解决“一个目标跨多个业务领域、要拆成几个小问题并行查、最后合并成一个结论”的问题；例如“帮我退昨天的订单”要同时看订单状态、退款规则、是否已取餐，再决定能不能退、怎么退。"),
        ("为什么不能只用工具/RAG？", "工具只会“按你说的去查一个点”，RAG只会“找一段资料”；它们不会自己判断“先查什么后查什么、哪两个专家结果冲突听谁的、发现高风险要不要停下来找人工”。"),
        ("这次升级具体改什么？", "① 把写死流程换成图编排；② 每个节点跑完能存档；③ 加人工节点；④ 每个专家只拿自己的工具；⑤ 每一步都有运行记录可查。"),
        ("用什么技术做？", "主选 Spring AI Alibaba Graph 的 StateGraph（Java 生态内），备选自研轻量图引擎；配套 MySQL 检查点、ToolCallback + ToolGuard、human_task 表、node_run 表、Micrometer trace。"),
        ("会把我现在的系统弄坏吗？", "不会一把切换：新增接口和开关，默认仍走老引擎；新引擎先 PoC、再灰度、出问题可切回。"),
    ], [4.4, 12.4], font_size=8.6)

    add_h1(doc, "1. 用一家餐厅讲懂多 Agent 工作流")
    add_h2(doc, "1.1 单体、单 Agent、多 Agent、RAG、工具，分别是什么")
    add_table(doc, ["词", "餐厅里的比喻", "在我们项目里的实际意思"], [
        ("单体应用", "一家饭店，所有事都在同一栋楼里干；后厨、收银、采购都在里面。", "整个真香外卖后端 `sky-take-out` 是一个 Spring Boot 进程，订单、菜品、AI、客服都在一个应用里。"),
        ("工具 TOOL", "你喊服务员“查一下 5 号桌点了什么”，他立刻去后台看账本。", "`getLatestOrder`、`searchMenu`、`getCart` 等受控函数；调它们能拿到真实数据。"),
        ("RAG", "客人问“这道菜辣不辣、团购券怎么用”，服务员去翻菜单规则手册再回答。", "从知识库检索规则/资料，再回答；知识不够就明确说无法确认，而不是编。"),
        ("单 Agent", "一个全能服务员，什么都会，但一次只能答一个方面，也容易忘。", "一次 LLM 对话；可带工具、RAG，但流程是线性的。"),
        ("多 Agent", "后厨里专门分工：一个负责查订单、一个负责售后规则、一个负责菜单库存、一个负责催单；最后由主管合成回答。", "`MultiAgentService` 把问题拆给 ORDER/REFUND/MENU/URGE 专家并行处理，再汇总。"),
        ("工作流", "值班经理按流程单安排：先接单→分派→做完→复核→交给客人，异常时走备用流程。", "WORKFLOW 路由分支；这次升级要把它从“硬写步骤”变成“可配置流程图”。"),
    ], [1.6, 6.2, 9.0], font_size=8.6)

    add_h2(doc, "1.2 一张图里的六个词：节点、边、条件边、并行、状态、检查点")
    add_table(doc, ["词", "大白话解释", "在本项目里怎么用"], [
        ("节点 Node", "流程里的一个“工种/步骤”，比如“规划”“查订单”“汇总”。", "`plan` 节点、`ORDER` 节点、`REFUND` 节点、`compose` 节点、`human_gate` 节点。"),
        ("边 Edge", "做完这一步下一步去哪。", "plan 完成后进入专家节点；专家完成后进 compose。"),
        ("条件边", "看结果再决定走哪条路，像“如果订单已取餐就去人工审批，否则直接告诉用户”。", "Validate 通过→直接返回；高风险→human_gate；失败→降级/重试。"),
        ("并行分支", "几个专家同时干活，不用排队。", "`ORDER`、`REFUND`、`MENU` 可以同时执行；最后统一汇总。"),
        ("状态 State", "一张流转单，记录这次任务的全部上下文（谁问的、哪个店、查到了什么、出错没有）。", "`userId/storeId/conversationId/message/plan/expertResults/errors`。"),
        ("检查点 Checkpoint", "游戏存档：每过一关存一次，死了/断电了从存档继续。", "每个节点完成后把 State 写入 MySQL；`resume(runId)` 从最近存档继续。"),
    ], [1.7, 6.3, 8.8], font_size=8.5)

    add_h2(doc, "1.3 为什么不是“全都让 LLM 自己决定”？")
    add_para(doc, "LLM 很强，但它不会天然保证“订单数据一定先查”“退款动作不会越权”“旁边那个专家别偷拿管理员的工具”。所以我们的设计是 **规则控制 + LLM 生成 + 工具只读 + 服务端校验**：")
    add_bullet(doc, "路由用规则优先，LLM 兜底：能确定是查订单就走 TOOL，不浪费模型。")
    add_bullet(doc, "工作流里，下一步走哪条边由**代码定义的条件**决定，不让模型自己决定“我想跳过检查”。")
    add_bullet(doc, "工具只读，写操作（退款、取消、补偿）不会让 Agent 直接执行，必须走审批或用户前端。")
    add_bullet(doc, "所有输出再走 `AnswerVerifier`/`AnswerSanitizer` 检查，防止答非所问/幻觉越界。")

    add_h1(doc, "2. 五个不足：哪里疼、为什么、怎么修")
    add_para(doc, "这五条就是上一张截图里的“不足”。下面每一条都按固定格式说：**现状 → 为什么会疼 → 用什么技术 → 本项目的例子 → 怎么验收**。")

    add_h2(doc, "2.1 不足一：流程写死，不是状态图")
    add_bullet(doc, "**现状**：`MultiAgentService` 的步骤写在 Java 方法里：Planner → 并发专家 → Composer。没有真正的条件边、循环、动态分支。")
    add_bullet(doc, "**为什么疼**：业务想改成“先查订单，如果已取餐就进入人工退款审批，否则直接走自动退款提示”，只能改代码重新发版；多一个专家或换顺序也得改代码。")
    add_bullet(doc, "**用什么技术**：StateGraph（状态流程图）——把每一步做成节点，用边/条件边连接；Spring AI Alibaba Graph 可表达节点、条件路由、并行、循环与状态合并。")
    add_bullet(doc, "**项目例子**：用户说“帮我退昨天的订单”，未来图可以这样走：① `plan` 判断需要 ORDER + REFUND → ② 并行查订单事实和退款规则 → ③ `compose` 合成建议 → ④ `validate` 看到“已取餐/高风险”→ 条件边转到 `human_gate` → 等待人工批准 → ⑤ 返回结果。")
    add_bullet(doc, "**怎么验收**：同一个问题图能按配置改变流程（例如去掉 REFUND 或增加一个检查节点）而不改 `WorkflowHandler`；能录制/导出流程图（若 Graph 支持）或输出节点编排；225 题评测不降。")

    add_h2(doc, "2.2 不足二：没有节点级 checkpoint，重启就从头再来")
    add_bullet(doc, "**现状**：只有整次运行结束后把 plan/trace/result 存进 `agent_collab_run`；跑到一半进程重启/重启部署，只能重新开始。")
    add_bullet(doc, "**为什么疼**：LLM 调用慢且要钱，工具查询也耗资源；如果用户已经等到第二个专家了，服务重启后要全部重跑，体验与成本都差。更重要的是，做人工审批时需要“暂停—恢复”，没有存档就做不到。")
    add_bullet(doc, "**用什么技术**：统一 State 对象 + 节点级 Checkpoint（序列化状态）+ MySQL 表 `agent_workflow_checkpoint` + 恢复接口 `resume(runId)` + 幂等/并发控制（状态 CAS、版本号）。")
    add_bullet(doc, "**项目例子**：用户提交跨域问题后，在 REFUND 专家执行前服务重启；重启后 `resume` 读取最后 checkpoint，知道“ORDER 已成功、结果是订单待接单、金额¥259”，只补跑 REFUND 和后续 `compose`，不再重复查订单。")
    add_bullet(doc, "**怎么验收**：集成测试里手动停掉进程→重启→调用 resume，能成功返回且不新建订单/通知；重复调用 resume 不重复执行；checkpoint 写库失败按策略中止并报错。")

    add_h2(doc, "2.3 不足三：HITL 人工介入能力弱")
    add_bullet(doc, "**现状**：工作流里没有“停下来等人”的节点；现有退款审批页面是独立业务页面，不是工作流中的一步。")
    add_bullet(doc, "**为什么疼**：AI 可以建议退款，但不能自己决定退钱；如果要“模型先生成退款方案，然后店长确认，确认后再继续回复用户”，现在没有统一机制把流程停住再继续。")
    add_bullet(doc, "**用什么技术**：Human-in-the-loop（HITL）——图里的 `human_gate` 节点；调用 `interrupt` 暂停、新建 `agent_workflow_human_task` 任务；管理端/工作台审批后调用 `resume`，把审批结果放进 State 继续。")
    add_bullet(doc, "**项目例子**：AI 判断该订单可退 ¥259 → `human_gate` 创建待审批任务并暂停 → 店长在平台端点击“同意退款”/“拒绝” → 工作流恢复：同意则提示用户退款已受理（真实退款仍由业务接口执行），拒绝则按规则说明原因；审批超时自动关闭并告知用户。")
    add_bullet(doc, "**怎么验收**：未审批前不会发生任何写动作；审批通过/拒绝/超时三条路径都能走通；重复审批/重复 resume 幂等；审计记录审批人、时间、意见。")

    add_h2(doc, "2.4 不足四：所有专家共用一套工具，角色约束只靠 Prompt")
    add_bullet(doc, "**现状**：`SpringAiAgent` 调用 LLM 时统一注入完整 `SpringAiTools`（8个只读工具）；`ToolRegistry.execute()` 只检查工具是否全局存在，不检查“你是谁、你能不能用”。角色区分只写在 Prompt 里。")
    add_bullet(doc, "**为什么疼**：Prompt 不是安全边界。模型可能被诱导调用不属于它角色的工具，或把不该给它的数据带进回答；面试官如果问“你怎么防越权”，只回答“我写在了提示词里”是不够的。")
    add_bullet(doc, "**用什么技术**：角色→工具白名单（配置/常量） + 按角色注入 `ToolCallback` + 服务端 `ToolGuard` 二次校验（角色、userId/storeId、参数枚举/范围） + 审计日志。核心是“工具注册权限在服务端，不在模型”。")
    add_bullet(doc, "**项目例子**：ORDER 专家只允许 `getLatestOrder`、`getCart`、`findStores` 等；REFUND 专家只允许 `getLatestOrder` 和相关查询。如果 LLM 企图调用一个不在白名单里的工具，`ToolGuard` 直接拒绝、记录角色/工具/原因，该专家返回错误，不会触达底层业务。")
    add_bullet(doc, "**怎么验收**：单元测试构造越权工具调用必须被拒；不同角色拿到的工具数量与白名单一致；跨门店 `storeId` 访问被拒；日志可查但脱敏。")

    add_h2(doc, "2.5 不足五：节点级可观测只有最终 trace_json")
    add_bullet(doc, "**现状**：现在只有最终 `trace_json` 列表（role/status/attempts/error），没有独立的节点记录、起止时间、父子关系、耗时与重试。")
    add_bullet(doc, "**为什么疼**：出问题时只知道“答案不对/降级了”，不知道慢在 Plan、哪个专家还是 Composer；也无法对比“升级前后”某节点耗时/失败率。")
    add_bullet(doc, "**用什么技术**：节点级 trace（traceId/runId/parent_node）+ `agent_workflow_node_run` 表（每节点一行：状态、耗时、重试次数、工具名、错误摘要）+ 结构化日志（MDC）+ Micrometer 指标 + 运营页时间线。")
    add_bullet(doc, "**项目例子**：用户某次退款咨询变慢，在 ops.html 打开这个 `traceId`，发现 `REFUND` 节点耗时 28 秒且 `attempt=2、status=TIMEOUT`；其它专家 0.8 秒成功；于是知道是退款规则检索/LLM 慢，而不是 Composer。")
    add_bullet(doc, "**怎么验收**：任意一次运行可以按 traceId 查到节点列表与时间；每个节点状态/耗时/重试/错误可显示；日志不泄露手机号/Tourist地址/Token；指标包含失败率/降级次数。")

    add_h1(doc, "3. 技术清单：对应功能、解释和例子")
    add_para(doc, "下面把这些技术按“它解决五个不足里的哪一条”归类。不需要背定义，记住“**它是什么/为什么用/项目中落点/例子**”就够了。")

    add_h2(doc, "3.1 编排与流程类")
    add_table(doc, ["技术", "大白话解释", "对应不足", "本项目用法 / 例子"], [
        ("Spring AI Alibaba Graph（SAA Graph）", "阿里基于 Spring AI 做的一套 Java 工作流/图编排框架，用节点+边描述 Agent 流程。", "①流程写死", "作为 graph 引擎首选：建 StateGraph，把 planner/expert/compose/validate/human_gate 做成节点。"),
        ("StateGraph", "一张“会记住当前状态”的流程图；每走一步状态都会更新。", "①", "`WorkflowState` 存 userId/storeId/plan/expertResults/errors；节点读它、改它。"),
        ("Node / Edge / ConditionalEdge", "步骤 / 下一步 / 按条件下一步。", "①", "plan 完后用条件边决定：需要专家→并行分支；不需要→人工/结束。"),
        ("Parallel Branch / Reducer", "并行：多个专家同时跑；Reducer：两个分支写同一字段时怎么合并。", "①", "ORDER/REFUND/MENU 并行；结果用 Map 合并；防止后写覆盖先写。"),
        ("LangGraph", "Python 生态最火的多 Agent 图框架，文档多。", "备选方案", "本项目不建议现在跨语言引入：会多一套 Python 服务与部署/鉴权成本。"),
        ("LangChain / LangGraph4j", "LangChain 是大模型应用工具箱；LangGraph4j 是 Java 版图编排社区实现。", "备选/参考", "LangChain 单独不解决状态图；LangGraph4j 可作为自研参考，但需自己评估维护度。"),
    ], [3.3, 5.6, 1.4, 6.5], font_size=8.0)

    add_h2(doc, "3.2 状态与持久化类")
    add_table(doc, ["技术", "大白话解释", "对应不足", "本项目用法 / 例子"], [
        ("State（显式状态）", "把任务需要的全部上下文装进一个可保存的对象，而不是藏在 ThreadLocal 内存里。", "②", "`WorkflowState` 含 userId/storeId/conversationId/slots/plan/results；节点只认 State。"),
        ("Checkpoint / Thread / Resume", "存档点/一条任务线程/读档继续。", "②", "每节点后写 `agent_workflow_checkpoint`；`runId` 是线程；`resume` 从最近存档继续。"),
        ("JSON 序列化 + MySQL MEDIUMTEXT", "把对象存成文本；MySQL 用 TEXT/MEDIUMTEXT 字段保存。", "②", "`state_json MEDIUMTEXT`；限制大小，存摘要不存大风；TTL 清理。"),
        ("MySQL 条件更新（CAS）", "只有状态还是我预期的那样才能改成新状态，防止两个人同时恢复同一条工作流。", "②", "`UPDATE run SET status='RUNNING' WHERE id=? AND status='PAUSED_HUMAN'`；影响 0 行则不执行。"),
        ("Flyway", "数据库版本管理工具，像应用的 Git 一样按版本执行 SQL。", "工程化", "新表放 `V57__agent_workflow_state.sql`，在现有 V56 后顺序执行。"),
    ], [3.0, 5.6, 1.2, 7.0], font_size=8.0)

    add_h2(doc, "3.3 人工审批与安全类")
    add_table(doc, ["技术", "大白话解释", "对应不足", "本项目用法 / 例子"], [
        ("HITL（Human-in-the-loop）", "流程里有一步必须问人（批准/补充信息），人答复后再继续。", "③", "`human_gate` 节点 + 人工任务表；高风险退款不自动执行。"),
        ("Interrupt / Resume", "暂停（把当前状态存起来）和恢复（读出来继续）。", "③", "graph 执行到 human_gate 时中断；审批回调触发 resume；重复 resume 幂等。"),
        ("人工任务表", "把“需要人处理什么、谁来做、结果是什么”记录下来。", "③", "`agent_workflow_human_task`：pending/approved/rejected/expired + 审批人 + 时间。"),
        ("RBAC + DataScope", "按角色授权 + 按商户/门店限制可见数据范围。", "④/安全", "管理员能看全部、商户老板看自己商户下门店、店长只看本店；工作流工具也走同样范围校验。"),
        ("ToolCallback / @Tool", "Spring AI 把 Java 方法包装成模型可调用的工具。", "④", "现有 8 个只读工具就是 `@Tool`；升级按角色只把允许的 ToolCallback 注入。"),
        ("ToolGuard / 白名单", "工具调用前的服务端门卫：你是谁、允许用什么工具、参数对不对、门店对不对。", "④", "REFUND 想调用 ORDER/MENU 以外工具会被拒绝并记审计；写工具本期不开放。"),
        ("Prompt 注入防护", "防止用户或外部文档里的恶意指令让模型做不该做的事。", "④/安全", "知识库文档视为不可信数据；工具权限靠服务端而非 prompt；输出经 AnswerVerifier/AnswerSanitizer。"),
    ], [3.1, 5.5, 1.2, 7.0], font_size=8.0)

    add_h2(doc, "3.4 可观测、灰度与测试类")
    add_table(doc, ["技术", "大白话解释", "对应不足", "本项目用法 / 例子"], [
        ("TraceId / NodeRun", "一次请求的身份证 + 每一步的运行小票。", "⑤", "`agent_workflow_node_run`：node_name/status/attempt/duration_ms/tool_names/error；ops.html 按时间线展示。"),
        ("MDC + 结构化日志", "给日志打标签，按 traceId 能把一次请求的所有日志串起来。", "⑤", "每个节点起止、工具名、耗时写日志；手机号/地址脱敏。"),
        ("Micrometer / Prometheus", "把运行指标（耗时、失败数、降级次数）记录并暴露给监控。", "⑤/运维", "后续接入 `wf_node_duration_ms`、`wf_node_fail_total`、`wf_fallback_total`；当前可先打日志。"),
        ("Feature Flag（特性开关）", "一个配置开关，决定用新功能还是旧功能。", "灰度/回退", "`sky.ai.workflow.engine=custom|graph`，默认 custom；出问题一键切回。"),
        ("Shadow（影子）运行", "新旧两套同时跑，只把旧结果给用户，新结果记下来对比。", "灰度/评测", "`shadow=true` 时 graph 结果只入表/日志，不写业务、不发通知；对比答案/耗时/失败率。"),
        ("JUnit + Mockito + 集成测试", "自动化的单元/接口测试：不靠人点页面来验证。", "质量", "Mock LLM 测 ToolGuard/条件边/重试；集成测试测 `/collab`/`resume`/V57 迁移。"),
        ("225 题分层评测", "200 条回归+24条验收+1条在线冒烟，按模块打分。", "回归门禁", "graph/custom 两套引擎都跑 225 题，确保新引擎不降通过率；记录 `wf_engine` 与 `traceId`。"),
    ], [3.3, 5.5, 1.2, 6.8], font_size=8.0)

    add_h1(doc, "4. 一次完整例子：从一句话到人工审批再到恢复")
    add_para(doc, "场景：用户说“帮我把昨天那单退了”，订单已接单但未取餐，金额 ¥259。以下是升级后的理想流程（设计目标，不是现在已经实现的功能）。")
    add_table(doc, ["步骤", "发生了什么", "用到的技术", "用户/系统看到什么"], [
        ("1. 用户发消息", "H5 携带登录 token、门店 id、会话 id 请求 `/user/ai/chat`。", "HTTP/JWT/DataScope", "AI 对话框显示“正在思考”。"),
        ("2. 路由", "`AgentRouter` 判断需要 WORKFLOW；进入 `GraphMultiAgentOrchestrator`。", "规则路由 + StateGraph 入口", "内部生成 `traceId=wf-...`，用户无感。"),
        ("3. 初始化 State", "写入 userId=5、storeId=1、conversationId、message、slots；创建 workflow_run=RUNNING。", "State + MySQL run 表", "—"),
        ("4. Plan 节点", "LLM 判断需要 ORDER + REFUND；输出可校验的角色 JSON。", "LLM + 严格 JSON 解析", "服务端日志：plan=[ORDER,REFUND]。"),
        ("5. 并行专家", "ORDER 查最新订单（已接单待取餐、¥259）；REFUND 查退款规则（未取餐 10 分钟自动通过/人工确认）。两个节点并行。", "并行分支 + 角色工具白名单 + ToolCallback", "用户看到“正在查询订单与售后规则”。"),
        ("6. 节点后存档", "每个节点结束后写 checkpoint 和 node_run（状态、耗时、工具名、重试次数）。", "MySQL checkpoint/node_run + TraceId", "运营页可查当前节点。"),
        ("7. Compose + Validate", "Composer 把两个专家结果合成 1–3 句；Validate 发现待接单/已接单退款属高风险动作，条件边进入 human_gate。", "LLM 汇总 + AnswerVerifier", "用户看到“已为你提交退款申请，正在等待商家确认”。"),
        ("8. human_gate 暂停", "创建人工任务：类型 REFUND_APPROVAL，等待店长/平台确认；workflow_run=PAUSED_HUMAN，记录 humanTaskId。", "HITL/interrupt + human_task 表", "平台端“待审批”出现一条任务。"),
        ("9. 审批后恢复", "店长同意；回调触发 resume，State 带上 decision=APPROVED；工作流进入结束节点并给用户答复。", "resume 接口 + 幂等键 + audit_log", "用户看到“商家已同意，退款将按原路径退回”；后台审计有记录。"),
        ("10. 异常分支", "若 REFUND 专家超时，节点记 TIMEOUT；Composer 仍用 ORDER 事实给出“可退款但需人工确认”；Validate 转入 human_gate，不整体失败。", "超时/重试 + DEGRADED + 条件边", "用户仍得到明确答复，不看到 500/堆栈。"),
    ], [2.2, 7.4, 3.8, 3.4], font_size=8.0)

    add_callout(doc, "这个例子说明什么", [
        "**图编排**让步骤可读、可改；**状态/checkpoint**让第 8 步停下来后还能继续；**HITL**让退款被人工确认；**工具白名单**保证 REFUND 专家不会乱查别的数据；**Trace**让每一步都能查。",
        "如果没有这些，当前实现只能“四个专家全跑完、给一个回答”；遇到中间要等人的流程，要么硬编码，要么根本做不到。",
    ])

    add_h1(doc, "5. 该选哪个方案？三种比喻讲清楚")
    add_table(doc, ["方案", "用生活比喻", "好处", "代价/风险", "我们建议"], [
        ("A. Spring AI Alibaba Graph", "买一套现成的乐高工作流套件：积木（节点/边/并行/检查点）都齐了，按图纸拼。", "在 Java 项目里直接用；概念齐全；以后想扩展、画图、接 checkpoint 都顺；与 Spring AI 工具模型契合。", "要先花 1 天验证版本能不能和现有 Spring Boot/Spring AI 共存；社区资料没有 Python 多。", "**首选试点**：先做 PoC，通过再逐阶段迁移。"),
        ("B. 自研轻量图引擎", "自己用木头削一套积木：想怎么拼都行，但要自己打孔、上漆。", "完全可控，不引入新依赖；现有团队能读能改；跟当前 trace/审批完全贴合。", "要自己写节点调度、状态序列化、恢复、并发、重试、loop 上限，工作量大且容易虫。", "**作为兜底/回退**，或 Phase 1 的临时实现。"),
        ("C. LangGraph（Python）边车", "另外开一家店：客人（请求）从你的店跑到隔壁 Python 店做完再回来。", "Python LangGraph 生态最成熟，文档/例子最多；以后独立做 AI 服务时合适。", "多一套语言/部署/运维/跨进程鉴权与 trace；工具要跨服务调用；对现在单体项目太重。", "**暂不做**；除非将来把 AI 拆成独立服务。"),
        ("D. Camunda/BPMN", "用OA审批的流程图软件来画AI流程。", "传统审批/表单强；流程标准。", "面向人的流程建模，对LLM动态角色/节点不自然；引入重。", "**不推荐本期**。"),
    ], [3.0, 4.4, 4.3, 3.8, 1.3], font_size=7.9)
    add_para(doc, "**版本提醒（不要踩坑）**：我们查过 Spring AI Alibaba 官方兼容表，SAA 1.1.2.2 对齐的是 Spring AI 1.1.2 + Spring Boot 3.5.8–3.5.10；社区也有 3.5.15/1.1.8 配置示例。所以不要直接改 pom 升主版本——先做一天 PoC，以现有 BOM 为准验证，过不了就走方案 B。", size=9.4)

    add_h1(doc, "6. 分阶段做什么？（你不需要一次做完）")
    add_table(doc, ["阶段", "用大白话说做什么", "产出", "怎么知道做完了"], [
        ("Phase 0：先试一天 PoC", "拿最小 Demo 试 SAA Graph 能不能跟当前 Spring Boot 共存；能跑通两条并行路和条件分支才行。", "PoC 代码/兼容结论", "能编译启动；图能跑通；不行就定方案 B。"),
        ("Phase 1：抽接口（不动行为）", "把现 MultiAgentService 包到统一的 `MultiAgentOrchestrator` 接口后面；加 State 类；默认还是老实现。", "一个可合并的 PR，行为不变", "225 题和现网表现一致；开关默认 custom。"),
        ("Phase 2：工具白名单 + 门卫", "给每个角色发自己的工具钥匙；加 ToolGuard 检查。", "白名单 + ToolGuard + 越权单测", "越权调用被拒；白名单数量符合预期。"),
        ("Phase 3：上真图编排（试点）", "把 plan/专家/compose/validate 改成 StateGraph 节点；加条件边/并行；开关 `engine=graph`。", "图引擎实现 + 开关", "WORKFLOW 用例通过；延迟不超 +20%；结果可对比。"),
        ("Phase 4：存档与读档", "每节点写 checkpoint；支持 resume；崩溃恢复扫描；重复恢复不重复执行。", "V57 表 + resume 接口 + 测试", "重启后 resume 成功；重复 resume 幂等。"),
        ("Phase 5：人工门（HITL）", "加 human_gate 和人工任务表；审批通过/拒绝/超时；审计；前端最小页面。", "HITL 流程 + 最小 UI", "高风险动作必经人工；三条路径测试通过。"),
        ("Phase 6：黑匣子", "每节点写运行记录；ops 页面看时间线；加耗时/失败指标。", "node_run + 运营页", "任意 run 能查每步；不泄露敏感信息。"),
        ("Phase 7：回归、影子、灰度", "custom 和 graph 都跑 225 题；shadow 双跑观察；灰度一小批用户，准备一键回退。", "回归报告 + 灰度记录 + 文档", "225 题不降；shadow 差异有解释；回退演练成功。"),
    ], [2.9, 6.8, 3.4, 3.7], font_size=8.2)
    add_callout(doc, "时间与顺序建议", [
        "**最小可演示闭环约 8–10 天**：Phase 0 → 1 → 2 → 3 → 7（真正状态图 + 工具安全 + 回归），够证明“图编排确实解决了问题”。",
        "**完整六项约 16–24 天**：再加 Phase 4 存档、5 人工、6 可观测。时间紧时优先做 Phase 2（门卫）和 Phase 6（黑匣子），这两项风险低、收益立竿见影。",
    ])

    add_h1(doc, "7. 测试怎么做？把五件事当“五个检查门”")
    add_table(doc, ["测试门", "测什么（大白话）", "例子/工具"], [
        ("门 1：单测门", "不启动真实服务，只测逻辑：条件往哪走、工具越权会不会拒、重试几次、降级文案对不对。", "JUnit+Mockito；Mock LLM 返回、Mock 工具；测 `ToolGuard` 越权必拒。"),
        ("门 2：接口门", "用真实数据库（测试库）跑通 `/user/agent/collab`、`resume`、审批、trace 查询；验证 V57 迁移可重复执行。", "Spring Boot Test + 测试 MySQL/Testcontainers；每轮清理临时数据。"),
        ("门 3：故障门", "故意让 LLM 超时/返回乱码、让单个专家失败、让 DB 写入失败、重启进程；看系统是否按设计降级/恢复。", "短超时配置 + Mock 抛异常；重启后 resume；重复审批回调两次。"),
        ("门 4：回归门", "把 225 题（回归 200/验收 24/线上 1）全部重跑，custom 与 graph 对比通过率与耗时；失败必须能解释原因。", "现有 `/admin/ai/ops/eval/run?split=...`；记录 `wf_engine` 与 `traceId`。"),
        ("门 5：灰度门", "shadow 模式让 graph 在旁边跑，只记录不生效；对比新旧答案/节点耗时/失败率；小范围真实用户切 graph。", "配置 `shadow=true`；观察表/日志；一键把 `engine=custom`。"),
    ], [2.2, 8.4, 6.2], font_size=8.5)
    add_para(doc, "**不要混淆**：10 并发同 Key 仅 1 单、20 并发抢单仅 1 成功，是“正确性/幂等验证”，不是性能压测；压测要看 TPS、P99、错误率、资源、连接池。", size=9.1, color=GRAY)

    add_h1(doc, "8. 如果你要讲给别人听：1 分钟 / 3 分钟版本")
    add_h2(doc, "8.1 1 分钟版（适合面试开场或汇报）")
    add_callout(doc, "照着说即可", [
        "“真香外卖现在的 AI 点餐管家在复杂问题上会走多 Agent 工作流：我自研了一个 Java 的 Supervisor–Specialist 编排器，Planner 拆角色，ORDER/REFUND/MENU/URGE 并行，Composer 汇总，并且有重试、共享超时和降级。”",
        "“但它有五个不足：流程写死在代码里、没有节点级 checkpoint、人工介入弱、专家共用一套工具、trace 只有最终一段 JSON。我的升级方案是在单体内部保留旧实现，抽象出编排接口，用 Spring AI Alibaba Graph 把流程改成真正的状态图，配 MySQL 检查点、human_gate 人工任务、角色工具白名单和 ToolGuard、节点级 node_run 与运营页，并按 Phase 0–7 灰度、225 题回归、可一键回退。”",
    ])
    add_h2(doc, "8.2 3 分钟版（讲清楚“为什么/怎么做/怎么验/边界”）")
    add_numbered(doc, 1, "**为什么做**：现在多 Agent 是硬编码固定流程；遇到顺序依赖、重启续跑、人工审批和安全边界时不够用。这是真实存在的五个不足，不是为技术而技术。")
    add_numbered(doc, 2, "**选型**：选 Java 内的 Spring AI Alibaba Graph 先做 PoC，因为与现有 Spring AI 工具模型同栈；备选自研轻量图引擎；暂不引入 Python LangGraph 边车和微服务拆分。版本兼容先验证，不硬升 Boot。")
    add_numbered(doc, 3, "**怎么做**：状态显式化 → 抽象接口和开关 → 工具白名单+ToolGuard → StateGraph 节点/条件边/并行 → checkpoint+resume → human_gate → node_run 可观测 → 影子/灰度。每一步独立 PR、独立验收。")
    add_numbered(doc, 4, "**怎么验**：单测覆盖越权和状态机；集成测试测恢复/幂等/人工审批；故障注入测超时/异常；225 题（200/24/1）不降；shadow 对比；回退演练。")
    add_numbered(doc, 5, "**边界**：不是生产级微服务，不接真实支付；写操作仍不自动执行；LLM 用外部 DeepSeek；checkpoint/HITL 是本期目标不是现成已经做完的能力。")
    add_h2(doc, "8.3 可能被追问的 6 个问题（附一句回答）")
    add_table(doc, ["问题", "可以这样回答"], [
        ("为什么不用 LangGraph？", "LangGraph 是 Python 生态，更强在生态和例子；但真香外卖后端是 Java，跨语言会多一套服务/部署/鉴权/观测，当前阶段不划算。先用 Java 的 SAA Graph 验证；未来拆独立 AI 服务时再考虑 LangGraph。"),
        ("为什么不用微服务/工作流引擎？", "这是编排层升级，不是拆系统；订单/退款/库存仍在一个 Spring Boot 事务里最稳。微服务和 BPMN 会引入网络、事务和部署复杂度，与当前收益不匹配。"),
        ("图编排能自动解决 HITL 和工具隔离吗？", "不能。图解决流程控制；checkpoint 要自己接 MySQL；HITL 要自己建人工任务/审批/resume；工具隔离必须在调用层注入白名单+服务端 ToolGuard，不能只靠 Prompt。"),
        ("SAA Graph 和 Spring AI 版本冲突怎么办？", "先做 1 天 PoC，以现有 BOM 验证；不通过不升主 Boot 版本，直接改自研轻量图引擎（或等版本兼容）。方案里已把 B 设为回退。"),
        ("你怎么防止模型越权/胡说？", "模型只输出建议和结构化计划；路由/条件/权限/写操作由代码控制；工具只读+白名单+ToolGuard；输出过 AnswerVerifier/AnswerSanitizer；高风险动作进 human_gate 审批。"),
        ("这个升级怎么证明不退化？", "225 题分层评测（回归 200/验收 24/在线 1）在新旧引擎各跑一遍；WORKFLOW 专项用例、故障注入、重启恢复、影子差异统计；任何下降都要解释并修复。"),
    ], [4.0, 12.8], font_size=8.5)

    add_h1(doc, "9. 十句话记住这次升级")
    for i, s in enumerate([
        "多 Agent 解决跨领域综合问题，TOOL 查事实，RAG 查规则，两者不可互相替代。",
        "当前实现 = 固定线程池 + 写死的 Supervisor–Specialist；不是状态图。",
        "五个不足：流程写死、无 checkpoint、HITL 弱、工具共用靠 Prompt、trace 只有最终 JSON。",
        "首选 Spring AI Alibaba Graph（StateGraph）做试点，先 PoC 验证版本，自研轻量图引擎兜底。",
        "State 必须显式化（含 userId/storeId），不能靠 ThreadLocal——这是存档与恢复的前提。",
        "checkpoint 是“每节点存档”，resume 是“读档继续”；要幂等、防并发双跑。",
        "HITL 不只是按钮：human_gate 节点 + 人工任务表 + 暂停/恢复 + 超时/审计；写操作仍需业务接口。",
        "工具隔离靠两层：按角色注入 ToolCallback + 服务端 ToolGuard；Prompt 只是提示，不是安全边界。",
        "节点级可观测 = traceId + node_run 表 + 耗时/状态/重试/错误 + 运营页时间线。",
        "全程可回退：默认 custom、`engine` 开关、shadow 双跑、225 题不降；先小步验证再灰度。",
    ], 1):
        add_numbered(doc, i, s, size=9.7)

    add_h1(doc, "附录：术语小抄（一页）")
    add_table(doc, ["术语", "最简单的解释"], [
        ("多 Agent", "多个分工不同的 AI 角色协作完成一个目标；本项目固定有 ORDER/REFUND/MENU/URGE。"),
        ("工作流/图编排", "把步骤画成节点和边，按条件走；比写死 if/else 更容易改、可暂停、可恢复。"),
        ("State（状态）", "这次任务的一张流转单，记录用户、门店、问题、查到的结果和错误。"),
        ("Checkpoint（检查点）", "游戏存档；每个节点后存一次；断电/报错/暂停后可从存档继续。"),
        ("Resume（恢复）", "读档继续执行；要防重复/并发，重复恢复返回同一结果。"),
        ("HITL", "Human-in-the-loop，流程中途停下来等人审批/补充，再继续。"),
        ("ToolGuard", "工具调用前在服务端查权限的门卫；ROLE/工具/门店/参数都要合规。"),
        ("Trace / NodeRun", "一次工作的身份证 + 每一步的小票（耗时、状态、重试、工具名、错误）。"),
        ("Shadow", "影子模式：新旧两套同时跑，只记录差异不给用户看，用来评估新方案。"),
        ("Degraded（降级）", "部分专家失败/超时，但已有结果仍能拼出可用的回答；会在状态和文案里标注。"),
        ("SAA Graph", "Spring AI Alibaba Graph，Java 里的 Agent 状态图编排框架，本项目试点选型。"),
        ("LangGraph", "Python 的 Agent 图编排框架，生态强；本项目当前不引入跨语言服务。"),
    ], [3.0, 13.8], font_size=8.5)

    save(doc, OUT_DOC)
    print("SAVED", OUT_DOC)


if __name__ == "__main__":
    build()
