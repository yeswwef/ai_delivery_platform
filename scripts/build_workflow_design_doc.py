# -*- coding: utf-8 -*-
from pathlib import Path
from docx.enum.text import WD_ALIGN_PARAGRAPH
from wf_doc_common import *

OUT_DOC = Path(r"D:\ai_delivery_platform\docs\reports\多Agent工作流升级-设计需求与实施步骤说明书.docx")
ASSETS = Path(r"D:\ai_delivery_platform\docs\reports\assets\agent_workflow")


def build():
    doc = init_document()
    add_page_number_footer(doc, "真香外卖 · 多 Agent 工作流升级说明书（设计版）")
    add_cover(
        doc,
        "TECHNICAL DESIGN · 2026",
        ["多 Agent 工作流升级", "设计需求与实施步骤说明书"],
        "现状评估 → 需求定义 → 目标架构 → 详细设计 → 分阶段实施 → 测试验收",
        [
            ("文档版本", "v1.0（设计评审版） · 2026-12-31"),
            ("适用项目", "真香外卖 · 多商户 AI 外卖平台（`D:\\ai_delivery_platform`）"),
            ("适用基线", "Spring Boot 3.5.x + Spring AI 1.1.x + MyBatis；Flyway 迁移至 V56；多 Agent 当前为自研 Supervisor–Specialist"),
            ("推荐路线", "Phase 0–1 先解耦与工具隔离；Phase 2–4 引入 Spring AI Alibaba Graph 试点 + checkpoint + HITL；Phase 5–7 做可观测、回归、灰度与回退"),
            ("工作量估算", "约 16–24 人日 / 3–4 周（单人节奏；不含 SAA 版本兼容性返工）"),
            ("配套文档", "《多Agent工作流升级-通俗技术说明书》（零基础讲解 / 对应功能技术解释 / 项目例子）"),
        ],
        "阅读对象：项目维护者、后端开发、AI 应用开发、测试与运维。本文给出可直接拆成 Issue 的设计与实施步骤；不修改现有代码，只是方案文档。",
        "真香外卖 · 多 Agent 工作流升级说明书 | 依据当前仓库代码与 2026-12-31 运行基线整理",
    )

    add_h1(doc, "0. 一页结论与阅读地图")
    add_callout(doc, "评审先看这三句", [
        "**目标不是“为了微服务/图编排而重写”**：保留现有 Spring Boot 单体、工具、RAG、评测与审批体系，只升级 MultiAgentService 这一块“编排骨架”。",
        "**顺序：先抽象与工具安全，再做状态图，再做持久化/HITL；每一步可开关回退**，不能让 225 题评测与订单/手工作流退步。",
        "**五个不足里，Spring AI Alibaba Graph 直接解决“图编排”，其余四项要配套改**：checkpoint 持久化、human_gate 人工任务、角色工具白名单、节点级可观测。",
    ])
    add_para(doc, "建议阅读顺序：决策者看第 0、3 章 → 开发看第 4 章 → 测试看第 6 章 → 运维看第 5、7 章。", size=9.4, color=GRAY)
    add_toc_map(doc, [
        ("第 1 章", "现状基线：当前多 Agent 是怎么跑的，五个不足的代码证据"),
        ("第 2 章", "需求定义：FR / NFR / 边界 / 验收口径"),
        ("第 3 章", "总体方案与技术选型：三种路线对比，推荐渐进式 SAA Graph"),
        ("第 4 章", "详细设计：状态、节点、checkpoint、HITL、工具隔离、可观测、DDL、API、配置"),
        ("第 5 章", "分阶段实施步骤与工作量：Phase 0–7，每步产出与验收"),
        ("第 6 章", "测试与验收方案：单测/集成/故障注入/225 题回归/影子对比"),
        ("第 7 章", "风险、回退与待确认问题"),
        ("附录", "当前代码入口与阅读清单、术语表"),
    ])
    add_callout(doc, "先给结论：三个“能解决”和两个“必须配套”", [
        "- **能解决**：① 图不是写死流程（条件边/循环/动态并行）由图引擎提供；② 节点级可观测可以借 Graph 节点回调 + `node_run` 落库；③ 图框架自带 checkpointer 接口，但“进程重启续跑”仍需要我们做 MySQL saver + resume 接口。",
        "- **必须配套**：③ HITL 不能指望图自己解决，要新增人工任务表、暂停/恢复协议、审批权限、超时/幂等；④ 角色工具隔离不能靠 Prompt，必须按角色注入 ToolCallback + 服务端 ToolGuard 二次校验。",
        "- **不建议一次全拆**：先做编排与状态持久化；订单/退款/履约仍保持本地事务边界，不引入分布式事务（Seata）与微服务拆分。",
    ])

    add_h1(doc, "第 1 章 背景与现状基线")
    add_h2(doc, "1.1 当前多 Agent 工作流的真实链路")
    add_para(doc, "先说清现状，避免把“已有能力”与“待升级目标”混在一起。当前 WORKFLOW 路由的代码链路如下（均为只读事实，2026-12-31 仓库状态）：")
    add_table(doc, ["阶段", "代码位置 / 类", "现在做什么", "输出 / 持久化"], [
        ("入口", "`AgentRouter` → `WorkflowHandler`", "规则/LLM 判断为复杂任务，进入 WORKFLOW 分支；把 userId、storeId、message 交给 MultiAgentService", "ChatResult(handler=WorkflowHandler, route=WORKFLOW)"),
        ("编排", "`MultiAgentService.collab()`", "固定 3 线程池 + `Supervisor–Specialist`：Planner 生成角色清单 → 并发调各专家完 → Composer 汇总", "`agent_collab_run`（plan_json / trace_json / result / status）"),
        ("角色", "ORDER / REFUND / MENU / URGE", "Planner 从 LLM 输出里按关键字解析，最多取前 3 个角色", "固定 4 个角色名，不支持新增角色声明"),
        ("专家执行", "`SpringAiAgent.runWithPrompt()`", "每个专家是一次独立的 ChatClient 调用；使用独立 conversationId；最多重试 2 次、共享 30 秒总超时", "统一注入完整 `SpringAiTools` 对象（8 个只读工具）"),
        ("汇总", "Composer Prompt + `compactAnswer()`", "把各专家 JSON 结果当材料，由 LLM 生成 1–3 句（≤120 字）回复；失败按固定模板兜底", "最终 answer；失败/超时标 DEGRADED"),
        ("失败兜底", "`WorkflowHandler`", "MultiAgentService 抛异常或返回空时，用当前门店实时事实兜底；否则固定“复杂任务暂时不可用…”", "不建工单，不进入人工，只给出局限"),
    ], [1.6, 3.2, 6.8, 5.2], font_size=8.4)
    add_para(doc, "可以把它概括为：“**用固定线程池把一个固定形状的 Supervisor–Specialist 手动拼出来**”，而不是一个可声明、可暂停、可恢复的工作流引擎。", size=9.4, color=GRAY)

    add_h2(doc, "1.2 现状关键有限性（五个不足的代码证据）")
    add_table(doc, ["不足", "代码证据", "业务影响"], [
        ("① 流程写死", "`MultiAgentService.collab()` 固定“Planner → 并发三类专家 → Composer”三步；条件只有异常回退；没有条件边、循环、动态并行。", "遇到“先退款咨询→若可退则计算金额→再给步骤”这类有顺序/分支的流程只能改代码。"),
        ("② 无节点级 checkpoint", "仅有 `agent_collab_run` 的最终 plan_json/trace_json/result/status；中途节点结果只在内存。", "进程重启、40s 超时后无法从中间恢复；必须从头跑，重复调用 LLM 与工具。"),
        ("③ HITL 能力弱", "工作流没有 human 节点与暂停协议；前端只有单独的退款处理页/审批页，不能从工作流中途“问用户/找人批”。", "高风险动作（退款/撤销/改地址）无法安全表达为“等人工批准后继续”。"),
        ("④ 工具隔离靠 Prompt", "`SpringAiAgent` 对每个专家一律 `.tools(tools)` 注入完整 `SpringAiTools`；`ToolRegistry.execute()` 只查全局白名单，不校验角色；角色 prompt 写了“别越权”但无服务端拦截。", "角色边界是“君子协定”，Prompt 注入或模型误用可能让 REFUND 专家查询订单/菜单之外的敏感数据。"),
        ("⑤ 节点级可观测弱", "`trace_json` 只是最终列表（role/roleName/answer/tools/status/attempts/error）；无独立 span、无 parent、无节点开始/结束时间。", "无法一眼定位慢在哪个节点，不能做节点级回归对比与告警。"),
    ], [2.0, 9.2, 5.6], font_size=8.5)

    add_h2(doc, "1.3 设计目标与非目标")
    add_table(doc, ["类别", "内容"], [
        ("目标", "在不破坏现有路由/工具/RAG/校验/评测的前提下，把 WORKFLOW 分支升级为**可声明、可恢复、可审计、可灰度**的编排层：状态图、节点级 checkpoint、human_gate、角色工具白名单、节点级可观测；并提供旧引擎回退。"),
        ("非目标（本期不做）", "不把单体拆成微服务（Nacos/Gateway 等见另一份微服务报告，Phase 3 以后再说）；不引入 Seata/TCC 分布式事务；不开放写操作给 Agent 直接执行；不替换 RAG/向量库/LLM；不要求一次性达到“生产级多活”。"),
        ("设计原则", "① 编排与业务域解耦；② 状态显式传递，不隐式依赖 `ThreadLocal`；③ 所有改变业务的动作走授权/校验/审批/事件；④ 每步可观测、可回退、可评测；⑤ 成本可控（复用现有 DeepSeek、超时/降级兜底）。"),
    ], [2.2, 14.6], font_size=8.9)

    add_h2(doc, "1.4 术语速查（先把词对齐）")
    add_table(doc, ["术语", "白话解释", "在本项目的落点"], [
        ("StateGraph", "用“节点 + 边”画出来的流程，而不是把步骤写进 if/else", "把 Planner → 专家 → Composer 改成可配置的节点图"),
        ("Node / Edge", "节点=一个步骤；边=下一步去哪；条件边=按结果选择下一步", "ORDER/REFUND/MENU/URGE 节点、human_gate 节点"),
        ("Checkpoint", "每走一步把状态存下来；断电/报错后可从存档继续", "每个节点执行完写 `agent_workflow_checkpoint`"),
        ("HITL", "Human-in-the-loop，流程中途停下来等人工审批/补充", "human_gate 暂停、审批通过后 resume"),
        ("ToolGuard", "工具执行前在服务端再查一次权限/参数的哨兵", "角色白名单 + storeId/userId 数据范围校验"),
        ("Trace / Node Run", "一次运行的 ID 与每一步的耗时/状态记录", "`traceId` + `agent_workflow_node_run`；运营页展示"),
        ("Shadow", "新旧两套编排同时跑，只对真实用户的旧结果生效，比较差异", "`shadow=true` 时记录 graph 结果用于对比"),
    ], [2.1, 6.8, 7.8], font_size=8.6)

    add_h1(doc, "第 2 章 需求定义")
    add_h2(doc, "2.1 背景需求与典型场景")
    add_bullet(doc, "**售后咨询顺序依赖**：用户问“帮我退昨天的订单”，需要 ORDER 先查订单状态/金额 → REFUND 根据金额和时效给规则 → 若涉及不可逆操作则 human_gate 等待人工批准 → 回复步骤。")
    add_bullet(doc, "**配餐/参谋多约束**：预算、人数、口味、不辣、现有优惠、库存等约束需要并行查阅后汇总；若某专家超时，应降级并在答案中说明而不是整体失败。")
    add_bullet(doc, "**服务恢复**：一次复杂工作流运行到第二节点时后端重启或 LLM 调用超时，恢复后应能从中断节点继续（避免重复下单/重复通知/重复计费）。")
    add_bullet(doc, "**审计与追责**：每个节点用了哪个工具、读了哪些数据、耗时、重试几次、谁审批、是否降级，要能按 `traceId` 查询并对比版本。")

    add_h2(doc, "2.2 功能需求 FR")
    add_table(doc, ["编号", "需求", "验收口径 / 证据"], [
        ("FR-01", "WORKFLOW 分支改为可声明的状态图（至少包含 plan、专家节点、compose、validate、条件分支）。", "新增 `MultiAgentOrchestrator` 接口，`GraphMultiAgentOrchestrator` 实现；旧 `custom` 仍在。"),
        ("FR-02", "配置开关切换引擎：`sky.ai.workflow.engine=custom|graph`；默认 custom，灰度后切 graph。", "不重启不能切换的话一期可接受重启；启动日志打印当前引擎；回退不需要改代码。"),
        ("FR-03", "状态显式：State 含 userId/storeId/conversationId/message/约束/专家结果/错误/预算/版本。", "无 `ThreadLocal` 依赖（除兼容层显式设置）；序列化 JSON 可在 checkpoint 中完整恢复。"),
        ("FR-04", "节点级 checkpoint：每个节点完成后持久化；支持 `runId` 查询、`resume(runId)` 从最近 checkpoint 继续。", "集成测试中重启应用后再 resume 成功；重复 resume 幂等返回同一结果。"),
        ("FR-05", "HITL：`human_gate` 节点可按条件暂停并创建人工任务（复用 `agent_approval` 或新增 `human_task`）；审批通过/拒绝后恢复或终止。", "待办接口/审批接口/超时关闭测试通过；未经批准不执行写操作；审计日志记录审批人。"),
        ("FR-06", "角色工具隔离：ORDER/REFUND/MENU/URGE 各自只拥有允许的工具集合；服务端 ToolGuard 校验角色、参数、storeId/userId。", "单测：越权工具调用被拒；不同角色可用工具数符合白名单；日志不含敏感参数。"),
        ("FR-07", "节点级可观测：每次运行生成 `traceId`，记录每个节点开始/结束、状态、耗时、重试、错误、工具名与结果摘要。", "`/admin/ai/workflow/runs/{runId}` 返回 trace；运营页可按时间线展示；DB 有 node_run 行。"),
        ("FR-08", "降级与回退：节点失败按重试策略重试；超出总预算标 `DEGRADED`；编排异常回退 custom，且记录 `FALLBACK`。", "故障注入（超时/空结果/异常）测试通过；对用户返回可用答案或明确人工兜底，不抛裸异常。"),
        ("FR-09", "响应兼容：保留现有 `id/plan/agents/result/status/degraded/successCount/failedCount/attempts`；新增 `workflowRunId/traceId/needHuman/humanTaskId` 等字段为可选。", "前端旧协议可用；新字段使用前通过开关开启；`WorkflowHandler` 仍返回 ChatResult。"),
        ("FR-10", "可回放与评测：保存必要输入摘要和 trace，支持按版本回放或影子对比；不污染真实用户会话。", "225 题评测基线不降；shadow 运行无用户可见副作用。"),
    ], [1.2, 8.5, 7.1], font_size=8.4)

    add_h2(doc, "2.3 非功能需求 NFR")
    add_table(doc, ["类别", "要求", "说明"], [
        ("性能", "WORKFLOW 响应 P95 不超过当前基线 +20%；单节点超时可控；总预算默认 30s 可配置。", "当前 llm 调用是主耗时；checkpoint/DB 写应是毫秒级，不与业务事务强绑定。"),
        ("安全", "所有专家工具调用必须服务端校验角色、userId/storeId；Prompt 注入不能越权；人类审批写 audit_log。", "不能依赖模型自律；trace / 日志脱敏手机号、地址、Token。"),
        ("可靠性", "进程重启可 resume；重复 resume/重复回调幂等；DB 不可用时降级回 custom 并给出兜底文案。", "checkpoint 写失败不能吞错；要有失败策略（继续但标 degraded / 或安全中止）。"),
        ("兼容性", "先 PoC 验证 Spring AI Alibaba Graph 与 Spring Boot 3.5.x / Spring AI 1.1.x 的兼容；如冲突则走自研轻量图引擎。", "不要把整个系统升级到不兼容的 Spring Boot 版本。"),
        ("可维护性", "图定义、节点、工具白名单、提示词分文件/分方法管理；配置外置；DDL 走 Flyway V57。", "代码评审要求：新增接口/类有注释；单测覆盖核心分支。"),
    ], [1.4, 8.2, 7.2], font_size=8.6)

    add_h2(doc, "2.4 范围边界")
    add_callout(doc, "本期做 / 本期不做", [
        "**本期做**：编排抽象层 + 图试点、checkpoint、HITL、角色工具白名单/守卫、节点级 trace 与运营页、回归与影子对比、配置开关和回退。",
        "**本期不做**：微服务拆分/注册中心/网关迁移；消息队列分布式事务；真实支付/真实 LLM 微调；多实例 WebSocket 改造；把写操作开放给 Agent 自动执行。",
        "**边界说明**：订单/退款/库存等业务写入仍由现有 Tool/Service 的已有权限/状态机执行；工作流只负责“调只读工具 + 产出建议 + 必要时请求人工审批”，不绕过服务层校验。",
    ])

    add_h1(doc, "第 3 章 总体方案与技术选型")
    add_h2(doc, "3.1 路线对比")
    add_table(doc, ["方案", "做法", "优点", "代价 / 风险", "结论"], [
        ("方案 A：Spring AI Alibaba Graph 试点（推荐）", "在现有 Java 单体内引入 SAA Graph 作为图引擎，抽象 MultiAgentOrchestrator；Plan/Expert/Compose/Validate/HumanGate 用 StateGraph 表达。", "Java/Spring 生态一致；图/条件边/并行/检查点概念完整；社区示例活跃；与 Spring AI 工具模型兼容好。", "需 PoC 验证版本兼容；社区文档成熟度不如 LangGraph；HITL/持久化要自己适配。", "推荐；先 PoC，后阶段切换。"),
        ("方案 B：自研轻量图引擎（Java）", "用状态机/拓扑排序实现 Node、ConditionalEdge、Loop、Retry 与自己的 checkpoint。", "完全可控、无新依赖；可完全复用现有 trace/配置；风险最低。", "需要自己写序列化/恢复/并发细节；图形编辑器等生态没有；工作量大。", "作为兜底/回退，或 Phase 1 的过渡实现。"),
        ("方案 C：LangGraph（Python）边车", "保留 Java 入口，把 WORKFLOW 编排交给 Python LangGraph 服务，通过 HTTP/gRPC/消息调用 Java 工具。", "LangGraph 生态与文档最成熟；图/checkpoint/HITL 示例多。", "新增语言栈与部署、跨进程 trace/鉴权、双倍运维成本；工具调用需跨服务，不符合项目 Phase 1 简洁目标。", "不建议现在做；未来独立 AI 服务时可考虑。"),
        ("方案 D：Camunda/BPMN 引擎", "用 BPMN 流程引擎编排，Java 集成较成熟。", "适合复杂人工流程、表单与审批。", "BPMN 建模学习与部署成本高，对 LLM 动态角色/节点不自然，重。", "不推荐本期。"),
    ], [2.5, 4.0, 4.0, 4.4, 1.9], font_size=8.0)
    add_callout(doc, "关键版本提醒", [
        "搜索到的 Spring AI Alibaba 官方版本表中，SAA 1.1.2.2 对齐 Spring AI 1.1.2 / Spring Boot 3.5.8–3.5.10；社区示例存在 Spring Boot 3.5.15 + Spring AI 1.1.8 + SAA 1.1.2.2 组合。",
        "因此必须先做一天 PoC：以现有 BOM 为准，检查依赖树冲突、启动、Graph 节点执行、流式/工具调用与 Basic 功能；PoC 不通过则自动切自研轻量图引擎，不强行升级主框架。",
    ])

    add_h2(doc, "3.2 目标架构总览")
    add_image(doc, ASSETS / "target_workflow_graph.png", width_cm=16.6,
              caption="图 3-1 目标态多 Agent 工作流总览（控制流 + 状态持久化 + 可观测 + 开关回退）")
    add_para(doc, "核心思想：**StateGraph 管控制流，MySQL 管状态持久化，ToolGuard 管权限，HITL 管人工，NodeRun 管可观测**。每个组件只解决一个维度，避免把安全/恢复/审计都压在 Prompt 或图引擎上。", size=9.7)

    add_h2(doc, "3.3 升级地图：五个问题到五项改造")
    add_image(doc, ASSETS / "workflow_gap_map.png", width_cm=16.6,
              caption="图 3-2 多 Agent 工作流升级地图：每个不足对应的技术组件与验收效果")

    add_h2(doc, "3.4 关键架构决策（ADR 摘要）")
    add_table(doc, ["编号", "决策", "理由 / 约束"], [
        ("ADR-01", "在现有单体内引入抽象接口 `MultiAgentOrchestrator`，按配置切换 `custom` / `graph` 引擎，不拆服务。", "保持交付风险低；业务事务与工具仍本地；可逐用户/版本灰度。"),
        ("ADR-02", "State 显式携带 userId/storeId/conversationId/slots/policy；编排节点与工具层不依赖隐式 ThreadLocal。", "这是 checkpoint 可序列化、可恢复、可测试的前提；ThreadLocal 只在入口兼容层设置。"),
        ("ADR-03", "初始实现选 SAA Graph（先 PoC），同时保留自研轻量图引擎作为兜底。", "避免被单一框架版本绑死；PoC 失败不阻塞交付。"),
        ("ADR-04", "checkpoint 与业务表分开存（`agent_workflow_checkpoint`），JSON 描述 State；不把大模型聊天全文无限塞入业务表。", "恢复只需要结构化状态；隐私/体量可控，保留 TTL。"),
        ("ADR-05", "HITL 复用审批域模型（优先 `agent_workflow_human_task` 关联 `agent_run/agent_approval`），人工审批后才能 resume；重复 resume 幂等。", "避免两套审批权限/审计；禁止写操作绕过人工。"),
        ("ADR-06", "工具隔离开两处：节点执行前按角色注入白名单 ToolCallback；`ToolGuard` 再校验角色+参数+数据范围。", "防 Prompt 注入与模型误调用；日志留存拒绝原因。"),
        ("ADR-07", "节点级可观测独立表 `agent_workflow_node_run` + 统一 `traceId`；旧 `agent_collab_run` 保留兼容字段。", "排障、性能分析、回归对比都需要；不依赖日志全文搜索。"),
        ("ADR-08", "所有变更走配置开关与灰度；上线顺序先只读链路，后审批/HITL；任何阶段保留一键切回 custom。", "风险可控，符合现有项目“可运行、可回退”的工程习惯。"),
    ], [1.2, 7.5, 8.1], font_size=8.4)

    add_h1(doc, "第 4 章 详细设计")
    add_h2(doc, "4.1 模块与接口改动")
    add_table(doc, ["模块 / 文件", "改造内容", "保持不变"], [
        ("`com.sky.ai.workflow.MultiAgentOrchestrator`（新增）", "接口：`collab(userId, storeId, message)`；返回值兼容 Map 或定义 `WorkflowResult`。", "对外入口 Controller 与现有响应字段。"),
        ("`com.sky.ai.workflow.graph.GraphMultiAgentOrchestrator`（新增）", "SAA Graph 实现：构建 StateGraph、注册节点、条件边、并行分支、重试与降级。", "专家仍复用 `SpringAiAgent`，不重写 LLM 调用。"),
        ("`com.sky.ai.workflow.custom.CustomMultiAgentOrchestrator`（迁移）", "把现 `MultiAgentService` 包一层实现同一接口，标记 `@ConditionalOnProperty(custom)`。", "现 MultiAgentService 的核心逻辑与提示词。"),
        ("`WorkflowHandler`", "只依赖 `MultiAgentOrchestrator` 接口；读取 traceId/workflowRunId；异常时按配置切引擎或兜底。", "ChatResult/路由返回结构。"),
        ("`SpringAiAgent` / `SpringAiTools`", "支持按角色传入 `ToolCallback[]`（或 ToolCallbackProvider）；`@Tool` 方法签名尽量不变。", "8 个只读工具的业务查询逻辑。"),
        ("`ToolRegistry` / 新增 `WorkflowToolGuard`", "增加角色→工具白名单；`execute(userId, role, name, args, storeId)` 校验角色/参数/数据范围/敏感工具。", "旧 `ToolRegistry.execute(userId,name,args)` 兼容保留给非工作流路径。"),
        ("`AgentCollabController` / 新增 WorkflowController", "保留 `/user/agent/collab` 兼容；新增 `resume`、`pending-human-tasks`、trace 查询 API。", "旧路径/旧字段。"),
        ("`application.yml` / `application-prod.yml`", "新增 `sky.ai.workflow.*` 配置（engine/shadow/checkpoint/retry/timeouts/role-tool-whitelist 文件）。", "现有 sky.ai.*、sky.jwt.*、sky.redis.* 配置。"),
    ], [4.2, 8.4, 4.2], font_size=8.2)

    add_h2(doc, "4.2 统一状态对象（WorkflowState）")
    add_para(doc, "State 是“可序列化的一次运行上下文”，必须显式、可恢复、可裁剪。建议字段如下（Java 类或 Map JSON 都可，Graph 状态类需可序列化）：")
    add_table(doc, ["字段", "类型", "说明"], [
        ("runId / traceId", "Long / String", "`agent_workflow_run.id` 与全链路追踪 ID（UUID/雪花），贯穿 node_run、日志、接口返回。"),
        ("userId / storeId / merchantId", "Long", "身份与数据范围；由入口拦截器解析后显式注入，节点不得再依赖 ThreadLocal。"),
        ("conversationId", "Long/String", "用户对话 ID；专家节点使用独立子 conversationId（现有 9000000+ 规则）以隔离记忆。"),
        ("message / normalizedMessage", "String", "原始输入与预处理后输入（脱敏、路由后的 query）。"),
        ("slots / constraints", "Map", "槽位与约束：人数、预算、口味、不辣、店铺、订单号、预算上限等。"),
        ("plan", "List<String>", "Planner 产出的角色/子任务顺序或并行清单（如 `[ORDER,REFUND]`），最多 3 个专家。"),
        ("expertResults", "Map<String, ExpertResult>", "每个角色的 answer/status/error/attempts/tools 摘要（不存超大原文）。"),
        ("errors / degraded", "List<String> / boolean", "失败与降级记录；Composer/Validate 读取以决定文案与是否需人工。"),
        ("humanTaskId / humanDecision", "Long / String", "暂停时记录人工任务 id；resume 时恢复审批结果。"),
        ("version / createdAt", "Integer / String", "工作流版本（如 `wf-2026-v1`）与创建时间；便于灰度对比与回放。"),
    ], [3.2, 2.6, 11.0], font_size=8.4)
    add_code(doc, """{
  "runId": 1024, "traceId": "wf-20261231-8f3a2c",
  "userId": 5, "storeId": 1, "merchantId": 1, "conversationId": 15680,
  "message": "帮我取消订单并告诉我多久退款",
  "slots": {"orderNo": "1797...", "reason": "不想要了"},
  "plan": ["ORDER", "REFUND"],
  "expertResults": {
    "ORDER":  {"status": "SUCCESS", "attempts": 1, "tools": ["getLatestOrder"], "answerSummary": "订单待接单，金额¥259"},
    "REFUND": {"status": "SUCCESS", "attempts": 1, "tools": ["getLatestOrder"], "answerSummary": "待接单可直接取消，订单2全额退"}
  },
  "degraded": false, "needHuman": true, "humanTaskId": 77
}""")

    add_h2(doc, "4.3 图节点与边设计")
    add_table(doc, ["节点 / 逻辑", "职责", "输入 → 输出", "超时/重试/降级"], [
        ("load_state（入口节点）", "读取会话槽位/约束、当前门店与历史摘要，初始化 State；创建 runId/traceId。", "请求 → State（含 plan 空）", "失败直接降级 custom 或返回明确错误。"),
        ("route / guard（可选图内节点）", "复核路由，判断是否仍需 WORKFLOW；过滤不应该进入工作流的纯知识/纯工具问题。", "State → decision", "异常按 custom 原逻辑处理。"),
        ("plan 节点", "调用 LLM 生成角色清单与子任务；限制 1–3 个角色、不允许写动作。输出严格 JSON（角色白名单）。", "State → plan", "LLM 失败/超时→按关键字 role fallback；最多重试 1 次；仍失败→给出手动方案/人工兜底。"),
        ("expert 节点 ×N（并行）", "各角色独立执行：从 State 取上下文、按角色拿工具白名单、调用 SpringAiAgent；输出结构化 JSON 摘要。", "State → expertResults[role]", "每专家 max-attempts=2、共享截止时间；超时/异常记 status=FAILED/TIMEOUT 并继续其他专家；不让单个失败阻塞整图。"),
        ("compose 节点", "汇总专家结果：事实优先（ORDER 优先）、冲突裁决、1–3 句≤120 字；标注降级。", "expertResults → answer draft", "LLM 失败用 compactAnswer 模板；仍失败用已有专家摘要第一条。"),
        ("validate 节点", "AnswerVerifier/AnswerSanitizer/角色越界/引用检查；判断是否需人工（高风险写动作）。", "draft → finalAnswer / needHuman", "校验失败可按规则重试一次或改文案；不可直接输出未通过校验的内容。"),
        ("human_gate 节点", "创建人工任务并暂停（interrupt）；审批结果写入 State 后 resume 到后续节点/结束。", "State → paused → resume", "超时未审批关闭任务；重复回调幂等；无权限审批 → 403 并审计。"),
        ("end 节点", "组装返回字段（answer/status/degraded/successCount/failedCount/attempts/traceId/needHuman），写最终 run 状态。", "State → WorkflowResult", "写库失败记录日志但尽量返回；供下一步补偿/重试。"),
    ], [2.9, 6.2, 3.8, 3.9], font_size=8.2)
    add_para(doc, "**边与控制流**：条件边建议至少有三处：Plan 后按 `plan` 是否为空/角色集合进入专家分支或直接人工兜底；专家后按 `needHuman` 进入 human_gate 或 compose；Validate 后按通过/失败进入 end 或重试/人工。任何循环必须设置 `maxIterations`（默认 1–2）防止无限循环。", size=9.4)

    add_h2(doc, "4.4 工具白名单与 ToolGuard（角色隔离）")
    add_para(doc, "现状 8 个只读工具齐全，不建议改工具语义；只增加“角色可见工具集合 + 服务端再校验”。白名单可先写在 Java 常量，后续可外置到配置文件/表：")
    add_table(doc, ["角色", "允许工具（初版建议）", "禁止 / 说明"], [
        ("ORDER 专家", "`getLatestOrder`、`getCart`、`findStores`（必要时 `getStoreInfo`）", "不可用菜单/催单工具；只读订单事实，不直接改订单状态。"),
        ("REFUND 专家", "`getLatestOrder`、`searchMenu`（判定菜品金额/退款口径时可选）", "不提供写退款接口；只输出规则建议或触发 human_gate。"),
        ("MENU 专家", "`searchMenu`、`recommendCombo`、`getStoreMenu`、`getStorePromotion`、`getStoreInfo`", "不提供订单明细/退款接口。"),
        ("URGE 专家", "`getLatestOrder`、`getStoreInfo`（配送/门店联系信息）", "不提供菜单管理/退款工具；不可发起真实催单写动作。"),
        ("RAG 专家（可选）", "只读知识检索接口（非 SpringAiTools）", "不接触用户订单与支付数据；若需要订单事实，由 ORDER 专家传入摘要。"),
    ], [2.3, 9.5, 5.0], font_size=8.4)
    add_callout(doc, "ToolGuard 最小校验规则（伪代码）", [
        "`role` 必须在白名单映射里；`name` 必须属于该角色允许集合；`userId` 与 `State.userId` 一致；`storeId` 等于 `State.storeId` 或在该用户允许的门店范围；参数长度/枚举校验。",
        "发现越权：记录审计（user/role/tool/reason），返回错误结果而不是继续调用工具；该错误会进入 expertResult.error 并影响 validate/needHuman。",
        "现有 `SpringAiTools` 通过统一 `ChatClient.tools(tools)` 注入；实现时用 Spring AI 的 `ToolCallback` 按角色筛选（或为每角色生成代理工具对象），避免只改 Prompt。",
    ])

    add_h2(doc, "4.5 Checkpoint 与恢复机制")
    add_para(doc, "目标：节点级持久化、进程重启可续跑、重复恢复幂等。State 存在 `checkpoint_json`（结构化、控制在几 KB~几十 KB，去掉大原文）；恢复接口先校验状态机与权限。")
    add_table(doc, ["场景", "处理规则"], [
        ("写 checkpoint 时机", "每个节点完成后、下一节点开始前，写一条 `agent_workflow_checkpoint`（node_name, state_json, version, trace_id, created_at）；同时写 `agent_workflow_node_run`。"),
        ("run 状态", "`PENDING/RUNNING/PAUSED_HUMAN/SUCCEEDED/DEGRADED/FAILED/CANCELLED`；每次状态变化更新 run 表与 updated_at。"),
        ("恢复 API", "`POST /user/ai/workflow/runs/{runId}/resume`（或内部/管理端接口）：从最近 checkpoint 加载 State 继续执行；带 If-Match/version 或独立幂等键，防并发双恢复。"),
        ("幂等与并发", "同一 run 只允许一个 active executor；DB 条件更新 `status='PAUSED_HUMAN'→'RUNNING'` 成功才继续；重复 resume 返回已有结果/明确提示。"),
        ("重启崩溃", "executor 启动恢复时扫描超时的 RUNNING 记录并标记 FAILED/需人工（避免僵尸 run 永久 RUNNING）；checkpoint 完整时可手动 resume。"),
        ("保留与清理", "默认保留 7–30 天 checkpoint，便于排障与回放；清理 job 归档/删除旧数据；不存敏感大字段（手机号、地址、Token）或脱敏。"),
        ("失败策略", "checkpoint 写失败：记录 ERROR 并按配置 `continue-on-checkpoint-fail=false` 默认中止，避免“看似成功不可恢复”；可用 custom 兜底。"),
    ], [2.7, 14.1], font_size=8.5)

    add_h2(doc, "4.6 HITL 人工介入设计")
    add_para(doc, "HITL 不是“多一个按钮”，而是可恢复工作流的一部分：**暂停(interrupt) → 人工任务 → 审批/补充 → resume → 继续或终止**。优先复用现有审批权限与审计（`approval:manage`、`audit_log`），但需明确与工单/客服工单的边界。")
    add_table(doc, ["维度", "设计"], [
        ("触发条件", "Validate/规则判断为高风险写动作（取消订单、退款、补发/赔付等）或信息缺失需用户补充；由工作流显式路由到 human_gate，不让模型自行决定“我批准了”。"),
        ("人工任务模型", "新增 `agent_workflow_human_task`（可关联现有 `agent_run/agent_approval`）：字段含 id/run_id/ticket_id/type/ask_text/options/status/assignee/decision/comment/created_at/decided_at/expires_at；状态 `PENDING/APPROVED/REJECTED/EXPIRED/CANCELLED`。"),
        ("暂停与恢复", "graph 调用 interrupt；前端/管理端返回 `needHuman=true, humanTaskId`。通过审批后调用 resume（内部由事件/接口触发），State 带上 `humanDecision`；拒绝则走结束/说明路径。"),
        ("接口（草案）", "`GET /user/ai/handoff/pending` 或 `/user/ai/workflow/human-tasks` 查当前用户待办；管理端 `GET /admin/handoff/tasks/{id}`、`POST /admin/handoff/tasks/{id}/decide`；复用平台人工客服工作台/ops.html 展示。"),
        ("幂等/超时/审计", "审批决策带版本号/幂等键；重复提交只生效一次；超时自动过期并记录；审批人、时间、意见写入 audit_log，敏感内容脱敏展示。"),
        ("与写操作关系", "工作流只负责“提出建议/生成审批请求”；真实退款/取消仍由现有业务接口在人工确认后执行，不由 Agent 直接调用写工具。"),
    ], [2.5, 14.3], font_size=8.4)

    add_h2(doc, "4.7 节点级可观测性")
    add_table(doc, ["组件", "内容"], [
        ("`agent_workflow_node_run` 字段（草案）", "id, run_id, trace_id, node_name, role, status(STARTED/SUCCEEDED/FAILED/TIMEOUT/SKIPPED), attempt, started_at, ended_at, duration_ms, tool_names, error_code, error_message(脱敏), input_summary, output_summary, parent_node。"),
        ("日志", "统一 traceId/runId 进 MDC；每个节点 start/end 日志；LLM 调用耗时、token 数（若可获取）、工具名；不打印完整用户消息/手机号/地址。"),
        ("指标", "wf_run_total{status}、wf_node_duration_ms、wf_node_fail_total{node/error}、wf_fallback_total、wf_human_wait_seconds、wf_checkpoint_fail_total；接入 Actuator/Micrometer（后续 Prometheus）。"),
        ("运营查询 API", "`GET /admin/ai/workflow/runs?status=&userId=&start_time=` 列表；`GET /admin/ai/workflow/runs/{runId}` 返回 run + node_run 时间线 + human tasks；权限 `ai:ops` 且平台管理员限定（复用 DataScope）。"),
        ("前端展示", "ops.html 新增“工作流运行”视图：run 列表、状态、耗时、节点瀑布图/时间线；点节点看工具/重试/错误摘要；支持复跑按钮仅用于评测，不直接写业务。"),
        ("回归对比", "eval/回归运行记录 wf_engine、model、prompt_version、runId；对比 custom vs graph 的通过率/延迟/失败节点分布，shadow 结果只入表。"),
    ], [3.2, 13.6], font_size=8.3)

    add_h2(doc, "4.8 数据模型与 Flyway V57（DDL 草案）")
    add_para(doc, "建议迁移文件：`sky-take-out/sky-server/src/main/resources/db/migration/V57__agent_workflow_state.sql`。以下为设计草案，实施时按 MySQL 语法与团队命名规范微调；不修改现有 `agent_collab_run` 的既有列，新增列与表兼容旧代码：")
    add_code(doc, """CREATE TABLE IF NOT EXISTS agent_workflow_run (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  trace_id VARCHAR(64) NOT NULL,
  user_id BIGINT NOT NULL,
  store_id BIGINT NULL,
  conversation_id BIGINT NULL,
  engine VARCHAR(16) NOT NULL DEFAULT 'graph',
  workflow_version VARCHAR(32) NOT NULL DEFAULT 'v1',
  status VARCHAR(24) NOT NULL DEFAULT 'RUNNING',
  input_summary VARCHAR(1000) NULL,
  result_summary VARCHAR(2000) NULL,
  degraded TINYINT NOT NULL DEFAULT 0,
  need_human TINYINT NOT NULL DEFAULT 0,
  error_message VARCHAR(500) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_wf_run_user (user_id, created_at),
  KEY idx_wf_run_status (status, created_at),
  UNIQUE KEY uk_wf_run_trace (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS agent_workflow_checkpoint (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  run_id BIGINT NOT NULL,
  node_name VARCHAR(64) NOT NULL,
  checkpoint_version INT NOT NULL DEFAULT 1,
  state_json MEDIUMTEXT NOT NULL,
  trace_id VARCHAR(64) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_wf_ckpt_run (run_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS agent_workflow_node_run (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  run_id BIGINT NOT NULL,
  trace_id VARCHAR(64) NOT NULL,
  parent_node VARCHAR(64) NULL,
  node_name VARCHAR(64) NOT NULL,
  role VARCHAR(32) NULL,
  status VARCHAR(24) NOT NULL,
  attempt INT NOT NULL DEFAULT 1,
  started_at DATETIME(3) NOT NULL,
  ended_at DATETIME(3) NULL,
  duration_ms INT NULL,
  tool_names VARCHAR(500) NULL,
  error_code VARCHAR(64) NULL,
  error_message VARCHAR(500) NULL,
  output_summary VARCHAR(1000) NULL,
  KEY idx_wf_node_run (run_id, started_at),
  KEY idx_wf_node_trace (trace_id, node_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS agent_workflow_human_task (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  run_id BIGINT NOT NULL,
  trace_id VARCHAR(64) NOT NULL,
  user_id BIGINT NOT NULL,
  store_id BIGINT NULL,
  task_type VARCHAR(32) NOT NULL,
  ask_text VARCHAR(1000) NOT NULL,
  options_json VARCHAR(1000) NULL,
  status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
  assignee_id BIGINT NULL,
  decision VARCHAR(32) NULL,
  comment VARCHAR(500) NULL,
  expires_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  decided_at DATETIME NULL,
  KEY idx_wf_ht_user (user_id, status),
  KEY idx_wf_ht_run (run_id),
  KEY idx_wf_ht_assignee (assignee_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
""")

    add_h2(doc, "4.9 API 与兼容性")
    add_table(doc, ["接口", "现状", "新增/调整（兼容旧字段）"], [
        ("`POST /user/agent/collab`", "返回 `{id, plan, agents, result, status, degraded, successCount, failedCount, attempts}`", "保留旧字段；新增可选 `workflowRunId`, `traceId`, `engine`, `needHuman`, `humanTaskId`；无配置时不启图引擎时行为不变。"),
        ("`POST /user/ai/workflow/runs/{runId}/resume`", "无", "恢复暂停/失败的可恢复工作流；需要当前用户校验；幂等键/版本校验；返回同结果结构或 202。"),
        ("`GET /user/ai/workflow/human-tasks`", "无", "用户端待补充/待确认任务列表（若 HITL 允许用户确认类任务）；可先只做管理端审批。"),
        ("`/admin/ai/workflow/runs` 等", "无", "运营列表/详情/trace；权限 `ai:ops` + 平台管理员 DataScope；只读为主。"),
        ("`WorkflowHandler` 的 ChatResult", "handler=WorkflowHandler, route=WORKFLOW，meta 含 agents/traces", "meta 增加 `workflowRunId/traceId/needHuman`；不改现有 `answer` 流式协议；异常回退文案保留。"),
    ], [4.1, 5.6, 7.1], font_size=8.2)

    add_h2(doc, "4.10 配置与开关（application.yml 草案）")
    add_code(doc, """sky:
  ai:
    workflow:
      engine: custom            # custom | graph
      shadow: false             # true 时双跑对比，只返回主引擎结果
      max-specialists: 3
      total-timeout-seconds: 30
      max-attempts: 2
      max-iterations: 2
      checkpoint-enabled: true
      checkpoint-retention-days: 30
      human-gate-enabled: false
      role-tool-whitelist:
        ORDER: [getLatestOrder, getCart, findStores]
        REFUND: [getLatestOrder, searchMenu]
        MENU: [searchMenu, recommendCombo, getStoreMenu, getStorePromotion, getStoreInfo]
        URGE: [getLatestOrder, getStoreInfo]
""")
    add_callout(doc, "配置原则", [
        "默认 `engine=custom` 与 `shadow=false`，保证部署后行为与现在完全一致；只有灰度环境显式切 `graph` 才走新路径。",
        "`shadow=true` 时 graph 运行必须加 `sideEffect=false`：禁止调用任何写接口、禁止发通知、不改变用户看到的答案；失败只记日志。",
    ])

    add_h2(doc, "4.11 降级、回退与故障处理")
    add_table(doc, ["故障", "预期行为"], [
        ("Graph 引擎初始化失败/依赖冲突", "启动日志告警，engine 回退 custom；健康检查可暴露 `workflow.engine`；不阻塞应用启动。"),
        ("单个专家超时/异常", "记录 node_run 失败与原因，继续其他并行专家；compose 在答案中标注降级；successCount/failedCount 正确。"),
        ("Composer/Validator 失败", "使用 compactAnswer/已有专家摘要；仍不行返回固定人工兜底文案（不暴露内部堆栈/模型原文）。"),
        ("checkpoint 写失败", "按 `continue-on-checkpoint-fail=false` 默认安全中止并回退 custom（记录错误）；不得假装可恢复。"),
        ("human_gate 超时", "任务过期、run 关闭/标记 CANCELLED，回复用户“人工未及时处理，已结束本次请求”，并保留客服入口。"),
        ("LLM 限流/欠费", "沿用现有 LLM 失败降级：纯工具/纯 RAG 路径可用；WORKFLOW 退化为单专家/固定文案，记录 `degraded`。"),
    ], [4.2, 12.6], font_size=8.5)

    add_h1(doc, "第 5 章 实施步骤与工作量")
    add_para(doc, "按“先解耦验证、再图编排、再持久化/人工/安全、最后可观测灰度”的顺序推进；每个 Phase 都有独立可验收产出，避免一次性大改。以下为单人估算，实际可按团队并行压缩。")
    add_table(doc, ["阶段", "目标与主要任务", "负责 / 产出", "验收标准", "估算"], [
        ("Phase 0：基线与 PoC", "整理当前 225 题评测、WORKFLOW 用例与 trace 基线；建 SAA Graph 最小 PoC（State/节点/条件边/并行）验证与 Spring Boot 3.5.x/Spring AI 1.1.x 兼容；失败则确认自研引擎方案。", "1 个 PoC 模块（可丢弃）；兼容性记录；`docs/reports/` 附录 ADR 更新。", "PoC 能跑通两条并行节点和一条条件边；现有应用能编译/启动；依赖冲突有明确结论。", "1–2 天"),
        ("Phase 1：接口抽象与状态外显", "新增 `MultiAgentOrchestrator`、`WorkflowState`、`WorkflowResult`；现 MultiAgentService 改为 `CustomMultiAgentOrchestrator` 实现；WorkflowHandler 只依赖接口；显式 userId/storeId 传入 State。", "代码合并 1 个 PR；旧行为不变。", "全部单测/接口回归通过；`engine=custom` 与旧版行为一致。", "2–3 天"),
        ("Phase 2：工具白名单与 ToolGuard", "定义角色→工具白名单；`SpringAiAgent` 支持按角色注入 ToolCallback；新增 `WorkflowToolGuard` 做角色 + userId/storeId + 参数校验与审计；补越权单测。", "工具隔离 1 个 PR；白名单配置。", "单测：每个角色只能调用白名单工具；跨 store 参数被拒；越权日志可查。", "2–3 天"),
        ("Phase 3：图编排试点（Plan/Expert/Compose/Validate）", "实现 `GraphMultiAgentOrchestrator`（SAA Graph）：StateGraph 建节点、条件边、并行专家、结束；保留提示词与 LLM；接入 `engine=graph` 开关。", "图引擎 PR；图拓扑说明/导出（若 Graph 支持）。", "WORKFLOW 用例通过；custom 与 graph 答案/状态可比较；P95 延迟不超基线 +20%。", "3–5 天"),
        ("Phase 4：Checkpoint 与恢复", "V57 迁移新增 run/checkpoint/node_run（先不启用 HITL 表可同版建好）；每节点落 checkpoint；`/resume` 接口；崩溃恢复扫描；幂等/并发控制。", "迁移 + 恢复接口 + 单测/集成测试。", "进程重启后从 checkpoint 继续成功；重复 resume 不重复执行；checkpoint 失败策略可测。", "3–4 天"),
        ("Phase 5：HITL 人工节点", "human_gate 节点 + `agent_workflow_human_task`（或复用审批表）；暂停/恢复协议；管理端/用户端待办接口；超时/幂等/审计；复用 `handoff:agent`/`approval:manage` 权限。", "HITL PR + 前端最小展示（可在现有页面加待审批卡片）。", "高风险动作必暂停等审批；通过/拒绝/超时三条路径测试通过；审计完整；写操作仍不自动执行。", "3–5 天"),
        ("Phase 6：节点级可观测与运营页", "node_run 落全字段；traceId 串日志；API/ops.html 新增工作流运行列表/时间线；指标埋点；失败对比。", "可观测 PR + ops.html 视图。", "任选一次 run 能看每个节点状态/耗时/工具/重试/错误；指标可见；日志无敏感明文。", "2–3 天"),
        ("Phase 7：回归、影子与灰度", "225 题全量回归（custom vs graph）、关键故障注入、shadow 双跑 1–3 天、灰度用户/门店切 graph、准备回退手册；更新文档/演示。", "回归报告；灰度与回退记录；文档更新。", "225 题（回归 200/验收 24/在线 1）不降；shadow 差异可解释；回退演练成功。", "3–4 天"),
    ], [2.7, 7.8, 3.6, 4.0, 1.3], font_size=7.8)
    add_callout(doc, "排期建议（最小可用闭环）", [
        "**最小闭环约 8–10 天**：Phase 0 PoC → Phase 1 抽象 → Phase 2 工具隔离 → Phase 3 图编排 → Phase 7 回归；得到真正的状态图、工具安全与可对比结果。",
        "**完整六项约 16–24 天**：再加 Phase 4 checkpoint、Phase 5 HITL、Phase 6 可观测；如时间紧，优先做 Phase 2（工具隔离）与 Phase 6（节点可观测），这两项 ROI 高且风险低。",
    ])

    add_h1(doc, "第 6 章 测试与验收")
    add_h2(doc, "6.1 测试层次与工具")
    add_table(doc, ["层次", "测什么", "建议方式 / 工具"], [
        ("单元测试", "State 序列化/反序列化；节点路由；Plan 解析与角色限制；重试/超时逻辑；ToolGuard 白名单/越权；降级/兜底；compactor/NoP。", "JUnit 5 + Mockito + AssertJ（项目 `spring-boot-starter-test` 已有）；外部 LLM 用 Mock/Stub。"),
        ("图引擎单测", "Graph 拓扑（条件边/并行/最大迭代）；节点异常传播；interrupt/resume；重复调用幂等。", "SAA Graph 测试入口或自研引擎纯单测；不依赖真实 LLM。"),
        ("集成测试", "`/user/agent/collab` 旧接口回归；`/resume` 成功/幂等/越权；checkpoint 落库；node_run/trace 查询；human_task 全生命周期；DB 迁移 V57。", "Spring Boot Test + Testcontainers MySQL（或独立测试库）+ Mock LLM；需清理临时数据。"),
        ("故障注入", "LLM 超时/返回非 JSON/返回空；单专家超时；DB 写失败；进程重启；重复审批回调；并发 resume。", "测试配置短超时 + mock 抛异常 + 重启脚本；检查响应与状态/日志。"),
        ("评测回归", "225 题：回归 200、验收 24、在线 1；另加 WORKFLOW 专项小集（跨域/人工/降级）与延迟对比。", "现 `/admin/ai/ops/eval/run?split=...`；记录 `wf_engine` 与 `traceId`；对比答案通过率/平均耗时/失败节点。"),
        ("前端/页面", "ops.html 工作流列表与节点时间线；human_task 展示/审批；用户端需要人工时的提示与恢复。", "浏览器 CDP/手工走查；截图留档；不阻塞旧页面。"),
        ("观察/灰度", "shadow 双跑差异统计：答案不同率、状态码差异、成本与耗时；告警阈值演练。", "按天报表 + 抽样人工复核 20–30 条差异；只看差异不自动判优。"),
    ], [1.9, 7.3, 7.6], font_size=8.3)

    add_h2(doc, "6.2 关键用例（验收前必过）")
    add_table(doc, ["编号", "场景", "预期结果"], [
        ("TC-01", "普通单工具/知识问题走 DIRECT/TOOL/RAG", "不进入 WORKFLOW；现有路由与答案不变。"),
        ("TC-02", "跨域问题（订单+退款）走 WORKFLOW", "plan 解析 2 专家；并行执行；compose 给出综合答案；trace 有 2 个专家节点。"),
        ("TC-03", "单专家超时/异常", "该专家节点 status=TIMEOUT/FAILED 且 attempts/error 记录；其他专家继续；总结果标 degraded，不抛 500。"),
        ("TC-04", "进程重启后 resume", "从最后 checkpoint 恢复，不重复已成功节点（幂等）；答案最终返回；不新建重复 run。"),
        ("TC-05", "重复调用 resume / 审批重复回调", "只执行一次，后续返回同一结果/明确提示；DB 状态不回退。"),
        ("TC-06", "角色越权 Tool 调用", "ToolGuard 拒绝并记审计；该专家返回错误；无数据泄露；单测断言异常/拒执次数。"),
        ("TC-07", "高风险写操作触发 human_gate", "run 进入 PAUSED_HUMAN，human_task=PENDING；未审批前不执行任何写操作；审批通过 resume，拒绝/超时关闭。"),
        ("TC-08", "checkpoint 写库失败", "按配置安全中止/降级，记录错误，不继续假装成功；不产生脏业务数据。"),
        ("TC-09", "Graph 引擎异常/配置非法", "回退 custom 并记 FALLBACK 日志；用户侧正常返回兜底；健康检查显示当前引擎。"),
        ("TC-10", "前端/运营页面", "ops.html 能按 run/trace 查看完整节点时间线与状态；不暴露手机号/地址/Token 明文。"),
    ], [1.2, 7.1, 8.5], font_size=8.4)

    add_h2(doc, "6.3 评测基线与门禁")
    add_callout(doc, "225 题评测（当前记录）", [
        "分层：regression 200 / acceptance 24 / online 1。参考 2026-12-28/29 的 evaluator 记录：最新回归 200/200、验收 24/24、在线冒烟 1/1（具体 runNo 见 `logs/eval_new_*.json` 或报告记录）。",
        "门禁：Phase 3/4/5/7 完成后必须跑全量 225 题；regression/acceptance/online 均不得下降；单用例失败必须给原因（不是只看通过率）。",
        "另建 WORKFLOW 专项 10–20 题（跨域、超时降级、HITL、权限/越权、恢复场景）；作为设计验收补充，不混入主 225 题口径。",
    ])
    add_para(doc, "**性能基线**：记录当前 WORKFLOW P50/P95 延迟与 LLM 调用次数，作为对比；不把“并发 10/20 验证”误写成压测；性能压测需单独设计（TPS/P99/错误率/资源/连接池）。", size=9.3, color=GRAY)

    add_h2(doc, "6.4 上线验收清单")
    for i, item in enumerate([
        "V57 迁移在测试库连跑两遍通过（幂等）；旧库可回滚方案明确。",
        "`engine=custom` 默认配置下 225 题与现网行为一致；`graph` 配置下 WORKFLOW 专项通过。",
        "工具白名单/越权用例通过；审计日志与 trace 不泄露敏感信息。",
        "重启恢复、重复 resume、并发恢复、审批超时/拒绝/通过用例通过。",
        "ops.html 节点时间线/工作流运行可查询，截图或演示记录留档。",
        "灰度开关与回退手册已演练；fallback 日志能看到 FALLBACK；对用户文案不暴露内部堆栈。",
    ], 1):
        add_numbered(doc, i, item, size=9.6)

    add_h1(doc, "第 7 章 风险、边界与待确认问题")
    add_h2(doc, "7.1 主要风险与缓解")
    add_table(doc, ["风险", "影响", "缓解措施"], [
        ("SAA Graph 与 Spring Boot 3.5.x/Spring AI 1.1.x 版本不兼容", "依赖冲突、启动失败或运行不稳定", "先做 1 天 PoC；不通过则用自研轻量图引擎；不升级主 Boot 版本；依赖管理锁定。"),
        ("图状态/checkpoint 序列化遗漏（大对象/Class）", "恢复失败或数据膨胀", "State 只放摘要/ID；限制字符串长度；单测 round-trip；TTL 清理。"),
        ("HITL 与现有客服/审批重复建设", "用户体验割裂、权限混乱", "统一复用审批域模型与权限；human_gate 只发请求，不直接写业务；明确与 handoff 工单边界。"),
        ("工具白名单误伤正常能力", "专家回答变差 / 任务失败率升高", "先记录 shadow 调用日志评估；保留全局只读工具兜底；经回归与人工抽检验证后开启。"),
        ("并发/重复 resume 导致重复工具副作用", "重复通知/重复外部调用", "工具全是只读；resume 用状态 CAS + 幂等键；若未来加写工具必须审批+幂等。"),
        ("范围膨胀到微服务/全系统重构", "交付延期、风险不可控", "明确非目标；每一项作为独立 PR/开关；先做编排和工具安全，不拆服务。"),
    ], [4.2, 4.1, 8.5], font_size=8.4)

    add_h2(doc, "7.2 待确认问题（需产品/技术负责人拍板）")
    for i, item in enumerate([
        "SAA Graph 版本是否允许作为试点依赖？若 PoC 失败，自研图引擎是否接受 3–4 天额外投入？",
        "HITL 的审批人是谁：平台管理员、店长还是工单客服？高风险操作清单（退款/取消/补偿/改价）由谁维护？",
        "checkpoint 中允许保存哪些用户输入/摘要？是否需数据脱敏与保留期限要求？",
        "graph 引擎切换是否需要按用户/门店灰度，还是全局开关？UI 是否需要展示“正在使用新引擎”？",
        "与现有手动作业/人工客服工单（handoff_ticket）的边界：WORKFLOW human_gate 是否单独一套任务，还是复用 handoff 工作台？",
    ], 1):
        add_numbered(doc, i, item, size=9.5)

    add_h1(doc, "附录 A 当前代码入口与阅读清单")
    add_table(doc, ["文件", "作用 / 关注的要点"], [
        ("`sky-take-out/sky-server/src/main/java/com/sky/ai/router/WorkflowHandler.java`", "WORKFLOW 分支入口；调用 `MultiAgentService.collab`、失败兜底；未来只依赖 `MultiAgentOrchestrator`。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/agent/service/MultiAgentService.java`", "Planner/专家并发/重试/共享超时/Composer/降级与持久化现状；重构对象。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/ai/agent/SpringAiAgent.java`", "`runWithPrompt` 创建 ChatClient；当前始终 `.tools(tools)` 注入完整工具；未来按角色筛选 ToolCallback。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/ai/agent/SpringAiTools.java`", "8 个只读工具（searchMenu/recommendCombo/getCart/getLatestOrder/findStores/getStoreInfo/getStoreMenu/getStorePromotion）；ToolContext 收集输出。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/ai/agent/ToolRegistry.java`", "全局工具白名单与执行器；目前无角色判断；未来接入 ToolGuard/角色白名单。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/agent/entity/AgentCollabRun.java`", "现协作运行实体；V57 新表保留它兼容旧接口。"),
        ("`sky-take-out/sky-server/src/main/resources/db/migration/V26__p4_collab_run.sql`", "现 `agent_collab_run` DDL；V57 参考命名与索引风格。"),
        ("`sky-take-out/sky-server/src/main/java/com/sky/ai/ops/AiOpsService.java`", "当前 LLM Judge fail-closed 与多 Agent 单测关联；回归评测基线参考。"),
        ("`sky-take-out/sky-server/src/main/resources/application.yml`", "现有 sky.ai.*、JWT、Redis 配置；新增 `sky.ai.workflow.*` 应放这里/各 profile。"),
    ], [8.7, 8.1], font_size=8.2)

    add_h1(doc, "附录 B 术语表")
    add_table(doc, ["术语", "解释"], [
        ("Story / Update / Event", "图执行单元：进入节点、节点内部处理、节点完成后的状态更新；本设计主要落在 Node/Edge 级。"),
        ("Interrupt / Resume", "在 human_gate 或需要用户输入时中断图执行并保存状态；收到审批/补充后从断点恢复。"),
        ("Thread / Checkpoint", "一条工作流运行线程（run）；checkpoint 是线程在某节点后的状态快照。"),
        ("RETRY / BACKOFF", "失败后按次数重试并等待；仅用于幂等只读工具/LLM 查询，写操作不自动重试。"),
        ("State schema / Reducer", "State 每个字段的类型与合并规则；并行节点写同一字段时需 reducer 定义（避免覆盖丢失）。"),
        ("ToolGuard / Whitelist", "工具调用前的服务端权限守门；白名单是角色→工具映射；不能仅靠 Prompt。"),
        ("Shadow", "双跑对比模式；旁路执行不影响用户结果，仅记录差异用于评估。"),
        ("Degraded", "部分专家超时/失败但仍有其他结果时的降级状态；返回答案需明确提示或由人工兜底。"),
    ], [3.4, 13.4], font_size=8.5)

    save(doc, OUT_DOC)
    print("SAVED", OUT_DOC)


if __name__ == "__main__":
    build()
