# -*- coding: utf-8 -*-
"""Build the Phase 1 retest result report (plain-language edition)."""
import sys
from pathlib import Path
from docx.enum.text import WD_ALIGN_PARAGRAPH
sys.path.insert(0, str(Path(__file__).resolve().parent))
from wf_doc_common import (
    GREEN, GOLD, GRAY, LIGHT_GREEN, LIGHT_YELLOW, LIGHT_RED, LIGHT_BLUE,
    add_cover, add_page_number_footer, add_h1, add_h2, add_h3, add_para,
    add_bullet, add_numbered, add_table, add_callout, add_code, init_document, save,
)

OUT = Path(r"D:\ai_delivery_platform\docs\reports\多Agent工作流升级-Phase1重新测试结果报告（口语版）.docx")


def build():
    d = init_document()
    add_page_number_footer(d, "真香外卖 · 多 Agent 工作流升级 Phase 1 复测报告")
    add_cover(
        d,
        "TEST REPORT · 2027-01-01",
        ["多 Agent 工作流升级", "Phase 1 重新测试结果报告"],
        "用大白话讲清楚：改了什么、怎么测的、结果是什么、没做到哪里",
        [
            ("测试日期", "2027-01-01 14:00 ~ 14:15（数据库恢复后复测）"),
            ("测试对象", "Phase 1 代码提交 6f32e61，临时端口 8082 启动的新包"),
            ("配套文档", "《多 Agent 工作流升级-设计需求与实施步骤说明书》"),
            ("一句话结果", "Phase 1 复测通过：单元/集成测试全过、接口冒烟正常、225 题评测无回退"),
            ("重要说明", "全部在临时 8082 上完成，8080 未动；测试完已停服务、端口已关"),
        ],
        "这份报告不是给评委看的，是给你自己看的。每个测试动词后面都写了“为什么这么做、用什么工具、看到什么算通过”。",
        "真香外卖 · 多 Agent 工作流升级 · Phase 1 复测",
    )

    # 0 一页结论
    add_h1(d, "0. 一页结论：通过了没有？")
    add_callout(
        d,
        "先看答案",
        [
            "**通过了。** Phase 1 的目标是“把多 Agent 的编排抽成一个可替换的接口，原来功能一点都不变”。这次在数据库恢复后重新跑了一遍，所有检查都过。",
            "**数字：** 单元测试 12/12、接口冒烟 1 次成功、验收评测 24/24、回归评测 200/200，失败用例 0，Judge 兜底/人工复核 0。",
            "**服务：** 新包在 8082 正常启动，健康检查返回 UP；接口返回老的 9 个字段一个不少；测试完已经停掉，没有留下 8082 进程。",
            "**结论：** Phase 1 可以算完成；要不要继续 Phase 2（工具白名单 ToolGuard）等你确认。",
        ],
    )
    add_table(
        d,
        ["检查项", "结果", "说明"],
        [
            ("数据库连通", "通过", "192.168.40.133:3306 已可达，之前的连接超时问题消失"),
            ("单元测试", "12/12", "5 个老多 Agent 测试 + 3 个配置测试 + 4 个编排接口测试"),
            ("打通 jar 包", "通过", "sky-server-1.0-SNAPSHOT.jar，123,445,277 字节"),
            ("服务启动", "通过", "8082，日志显示 Started SkyApplication，24.012 秒"),
            ("健康检查", "PASS", "GET /actuator/health → 200 {\"status\":\"UP\"}"),
            ("多 Agent 接口", "通过", "POST /user/agent/collab code=1，返回旧 9 字段，状态 SUCCEEDED"),
            ("验收评测", "24/24", "EV20270101141053，100%，平均 391ms"),
            ("回归评测", "200/200", "EV20270101141354，100%，平均 883ms"),
            ("失败用例 / 降级", "0 / 0", "failedCases=0、judgeFallback=0、needsReview=0"),
        ],
        [3.8, 2.2, 10.7],
        font_size=8.9,
    )

    # 1 Phase1 干的啥
    add_h1(d, "1. Phase 1 到底改了什么（大白话）")
    add_h2(d, "1.1 改之前：一根绳上拴了三个铃铛")
    add_para(d, "以前 WorkflowHandler、AgentCollabController、AiServiceImpl 三个类都是直接抓 MultiAgentService 来干活。我们想以后换一个“更聪明的工作流引擎”，就必须把这三个地方全翻一遍；而且测试时很难单独把编排逻辑拎出来测。")
    add_h2(d, "1.2 改之后：中间加了一块“插座面板”")
    add_bullet(d, "新增 **MultiAgentOrchestrator（编排接口）**：规定“给我一个 WorkflowState，我还你一个 WorkflowResult”。上层只认这个接口，不认具体实现。")
    add_bullet(d, "**CustomMultiAgentOrchestrator（适配器）**：把接口调用转给老的 MultiAgentService，老逻辑原封不动；返回字段也保持和以前一模一样。")
    add_bullet(d, "**WorkflowHandler / AgentCollabController / AiServiceImpl** 改成只依赖接口；**application.yml** 增加 `sky.ai.workflow.engine: custom` 和 `shadow: false` 两个开关。")
    add_bullet(d, "**WorkflowEngineConfiguration**：以后 `engine=graph` 才走新引擎；当前写 graph 会直接启动报错，避免“悄悄地跑了一个半成品”。")
    add_h2(d, "1.3 文件清单")
    add_table(
        d,
        ["类型", "文件", "作用"],
        [
            ("新增", "ai/workflow/MultiAgentOrchestrator.java", "编排接口：orchestrate、listRuns"),
            ("新增", "ai/workflow/WorkflowState.java", "统一入参：userId/storeId/message/runId/agents 等"),
            ("新增", "ai/workflow/WorkflowResult.java", "统一出参：toMap() 保证老 9 个字段不变"),
            ("新增", "ai/workflow/WorkflowProperties.java", "读取 sky.ai.workflow.* 开关"),
            ("新增", "ai/workflow/CustomMultiAgentOrchestrator.java", "把接口调用转给老的 MultiAgentService"),
            ("新增", "ai/workflow/WorkflowEngineConfiguration.java", "按 engine 值装配实现；graph 暂报错"),
            ("修改", "ai/router/WorkflowHandler.java", "改为通过接口调用，兜底文案不变"),
            ("修改", "controller/user/AgentCollabController.java", "改为通过接口调用，接口路径不变"),
            ("修改", "service/impl/AiServiceImpl.java", "复杂意图分支改为通过接口调用"),
            ("修改", "resources/application.yml", "增加 sky.ai.workflow.engine/shadow 配置"),
            ("新增测试", "WorkflowOrchestratorTest（4 个）", "适配器委托、字段兼容、控制器、Handler 兜底"),
            ("新增测试", "WorkflowEngineConfigurationTest（3 个）", "默认 custom、graph 报错、属性注入"),
        ],
        [1.8, 7.3, 7.6],
        font_size=8.6,
    )

    # 2 测试步骤流程
    add_h1(d, "2. 这次复测的完整步骤（按时间顺序）")
    add_para(d, "你可以把这一节当成“操作录像的文字版”。每一步都写了工具、命令、判断标准和实际看到的结果。")
    add_table(
        d,
        ["步骤", "用了什么方式 / 工具", "做了什么", "结果"],
        [
            ("1. 看数据库", "PowerShell :: Test-NetConnection", "检查 192.168.40.133:3306 通不通", "True（通）"),
            ("2. 跑单元测试", "Maven + JUnit + Mockito", "跑 3 个测试类：老多 Agent 5 个、配置 3 个、编排 4 个", "12/12 通过，TEST_EXIT=0"),
            ("3. 看日志", "Windows PowerShell 读取测试输出", "确认没有 failure/error", "只有不可用的 Redis 测试等旧警告，不影响结果"),
            ("4. 打包", "Maven package -DskipTests", "把改过的代码打成可运行 jar", "生成 sky-server-1.0-SNAPSHOT.jar"),
            ("5. 起服务", "D:\\jdk17\\bin\\java.exe + Start-Process", "在 8082 端口起 dev 环境新包（独立于用户的 8080）", "日志 Started SkyApplication，24.012 秒"),
            ("6. 健康检查", "HTTP GET /actuator/health", "确认进程不是“假活”而是真能服务", "200 {\"status\":\"UP\"}"),
            ("7. 接口冒烟", "Python urllib + demo/123456 登录", "打 POST /user/agent/collab，传一句真实请求", "code=1，约 2.36 秒，旧 9 字段齐全，SUCCEEDED"),
            ("8. 跑 225 题", "脚本调 /admin/ai/ops/eval/run", "分别跑 acceptance 24 题和 regression 200 题", "acceptance 24/24，regression 200/200"),
            ("9. 停服务", "Get-CimInstance 找 8082 的 java 进程 → Stop-Process", "清掉临时进程，避免挂后台", "PID 13088 已停，8082 不再监听"),
        ],
        [2.6, 4.5, 5.6, 4.0],
        font_size=8.3,
    )

    # 3 逐项细看
    add_h1(d, "3. 逐项结果细看")
    add_h2(d, "3.1 单元测试：12 个，全部过")
    add_para(d, "单元测试就是“不开真实服务、不调真模型，用假的替身把一小段逻辑摆出来单独验”。比如把 MultiAgentService 换成 Mockito 假对象，看适配器有没有老实转交、返回字段有没有少。")
    add_table(
        d,
        ["测试类", "数量", "验的是什么", "结果"],
        [
            ("MultiAgentServiceTest", "5", "原有规划/专家并发/超时/降级逻辑", "全部通过"),
            ("WorkflowEngineConfigurationTest", "3", "默认 engine=custom、显式 graph 报错、properties 默认值", "全部通过"),
            ("WorkflowOrchestratorTest", "4", "Custom 委托、toMap 兼容 9 字段、AgentCollab 委托、WorkflowHandler 失败兜底", "全部通过"),
        ],
        [5.0, 1.2, 8.4, 2.1],
        font_size=8.7,
    )
    add_callout(
        d,
        "为什么会出现过一次失败？",
        [
            "第一次跑配置测试时，Mockito 的假 Bean 和 Spring 的 `@Autowired` 打架了。解决办法是用 `AnnotationConfigApplicationContext` 手动 `registerSingleton` 把假对象塞进去，这样既不起整个 Spring Boot 容器，又能验证 bean 装配逻辑。",
        ],
        fill=LIGHT_YELLOW,
        accent=GOLD,
    )
    add_h2(d, "3.2 接口冒烟：请求和返回长什么样")
    add_para(d, "发的是 POST /user/agent/collab，请求头 authentication 带 demo 用户的 JWT，消息是“请用一句话说明你能做什么，并查一下我的订单”。")
    add_table(
        d,
        ["返回字段", "实际值", "用大白话解释"],
        [
            ("code", "1", "业务成功"),
            ("data.id", "208", "这次协作运行的编号"),
            ("data.plan", "{\"agents\":[\"ORDER\"]}", "规划器决定只叫 ORDER（订单）一个专家"),
            ("data.status", "SUCCEEDED", "整体跑成功"),
            ("data.degraded", "false", "没有发生降级"),
            ("data.successCount", "1", "1 个专家成功"),
            ("data.failedCount", "0", "0 个专家失败"),
            ("data.attempts", "2", "记录的执行尝试次数（与旧实现一致）"),
            ("data.agents[0].tools", "getLatestOrder → 成功", "ORDER 专家真去查了订单，不是空口编"),
            ("data.result", "“我能帮您查订单、看购物车、判断能否取消，也能按人数和预算推荐菜品；您最近一笔订单已取消且未支付，不用操作。”", "模型根据工具事实生成的中文回答"),
        ],
        [3.6, 7.3, 5.7],
        font_size=8.6,
    )
    add_para(d, "返回的顶层字段恰好还是旧的 9 个：agents、attempts、degraded、failedCount、id、plan、result、status、successCount。上层前端和旧调用方完全不用改。")
    add_callout(
        d,
        "为什么前端没改也能接上？",
        [
            "WorkflowResult.toMap() 故意只输出老字段。新加的 traceId/runId/needHuman 这些是给后续 Phase 3/4 预留的，现在不往接口外面增加，老协议零破坏。",
        ],
        fill=LIGHT_BLUE,
        accent="2F6FB3",
    )
    add_h2(d, "3.3 225 题评测：验收 24/24、回归 200/200")
    add_para(d, "这两套题是项目的“体检表”：acceptance 24 题是必须答对的验收题；regression 200 题是防止改坏的回归题。它们由 admin 账号触发，后台跑真实路由/RAG/工具/LLM，最后用 LLM Judge + 规则复核打分。")
    add_table(
        d,
        ["评测集", "运行号", "题数", "通过", "得分", "平均耗时", "失败 / 兜底 / 人工复核"],
        [
            ("acceptance", "EV20270101141053", "24", "24", "100.0", "391ms", "0 / 0 / 0"),
            ("regression", "EV20270101141354", "200", "200", "100.0", "883ms", "0 / 0 / 0"),
        ],
        [1.9, 4.2, 1.1, 1.1, 1.2, 2.2, 4.9],
        font_size=8.6,
    )
    add_para(d, "说明：这不是性能压测，只能证明“功能没变、答案合格”。它也不能代替 Phase 3 之后新增的 WORKFLOW 专项用例。结果原文保存在 logs/eval_new_acceptance.json 和 logs/eval_new_regression.json。")

    add_h2(d, "3.4 全部证据文件")
    add_table(
        d,
        ["证据", "路径"],
        [
            ("单元测试复跑日志", "logs/phase1_tests_retest.log"),
            ("服务启动输出", "logs/phase1_retest_8082.log"),
            ("服务启动错误输出", "logs/phase1_retest_8082.err.log"),
            ("接口冒烟响应（UTF-8）", "logs/phase1_collab_smoke_utf8.json"),
            ("验收评测原始 JSON", "logs/eval_new_acceptance.json"),
            ("回归评测原始 JSON", "logs/eval_new_regression.json"),
            ("评测 stdout", "logs/phase1_eval_acceptance.out.txt / logs/phase1_eval_regression.out.txt"),
            ("代码提交", "分支 feature/agent-workflow-upgrade，commit 6f32e61（本地，未 push）"),
        ],
        [5.0, 11.6],
        font_size=8.8,
    )

    # 4 踩坑
    add_h1(d, "4. 这次复测踩了哪些坑、怎么解决的")
    add_table(
        d,
        ["现象", "为什么会这样", "怎么处理"],
        [
            ("第一次跑单元测试配置类失败", "Mockito 假 Bean 和 Spring 自动注入的候选冲突", "改用 AnnotationConfigApplicationContext 手动注册单例；3 个测试通过"),
            ("之前启动 8082 失败：Connection timed out", "项目连的是 VM 上 192.168.40.133:3306 的 MySQL，当时数据库没开", "用户打开数据库后 Test-NetConnection=True，重跑通过"),
            ("PowerShell 日志里中文像乱码", "Windows 控制台默认编码不是 UTF-8，显示层问题", "改用 Python urllib 按 UTF-8 读取并保存 JSON，确认中文正常"),
            ("测试文件没被 Git 跟踪", "sky-take-out/.gitignore 里有 *Test.java 和 **/test/", "这次用 git add -f 强制加入测试文件；后续如果要回退，注意别误删"),
            ("设置 engine=graph 不生效", "这是 Phase 1 故意设计的“快速失败”，不是 bug", "Phase 1 只做接口；graph 实现留给 Phase 3。用默认 custom 才可启动"),
        ],
        [4.8, 6.3, 5.5],
        font_size=8.5,
    )

    # 5 解释几个名词
    add_h1(d, "5. 花 1 分钟看懂几个词")
    add_bullet(d, "**接口 / 适配器**：接口像“插座标准”，适配器像“转换插头”。上层只看到插头能插进去，不关心后面接的是旧电线还是新发电机。")
    add_bullet(d, "**单元测试**：不启动整个系统，用假的数据库/模型替身单独测一段代码。它跑得快，用来抓“小改动把老逻辑带坏”的问题。")
    add_bullet(d, "**Mockito**：造“假对象”的 Java 工具，用来验证某个方法有没有被调用、传了什么参数、返回什么。")
    add_bullet(d, "**健康检查 /actuator/health**：给运维探针看的接口。返回 UP 表示进程和关键依赖正常，不是只代表端口开着。")
    add_bullet(d, "**验收 / 回归评测**：验收证明“该对的要对”，回归证明“之前对的没被改坏”。acceptance 和 regression 是两批题，不重复计算。")

    # 6 复现步骤
    add_h1(d, "6. 你可以照着复现的命令（本机 PowerShell）")
    add_code(d, 'Test-NetConnection 192.168.40.133 -Port 3306\n'
                'D:\\maven\\apache-maven-3.9.4-bin\\apache-maven-3.9.4\\bin\\mvn.cmd -q -f sky-take-out\\pom.xml -pl sky-server -am test `\n'
                '  "-Dtest=WorkflowOrchestratorTest,WorkflowEngineConfigurationTest,MultiAgentServiceTest" "-Dsurefire.failIfNoSpecifiedTests=false"\n'
                'D:\\maven\\apache-maven-3.9.4-bin\\apache-maven-3.9.4\\bin\\mvn.cmd -q -f sky-take-out\\pom.xml -pl sky-server -am package -DskipTests\n'
                '$env:AI_API_KEY = "<从 deploy/.env 的 AI_API_KEY 读取>"\n'
                'Start-Process -FilePath D:\\jdk17\\bin\\java.exe -ArgumentList @("-Duser.timezone=Asia/Shanghai","-Dfile.encoding=UTF-8","-jar","sky-take-out\\sky-server\\target\\sky-server-1.0-SNAPSHOT.jar","--server.port=8082","--spring.profiles.active=dev")\n'
                'Invoke-WebRequest http://127.0.0.1:8082/actuator/health\n'
                'python logs\\eval_new_acceptance.py acceptance\n'
                'python logs\\eval_new_acceptance.py regression')
    add_para(d, "注意：这只是复现说明，真实操作里请自己保管密钥；不要提交 `.env` 或包含密钥的日志。", size=9, color=GRAY)

    # 7 下一步
    add_h1(d, "7. Phase 1 完成后，下一步是什么")
    add_para(d, "Phase 1 的验收已经通过，代码保存在本地分支 feature/agent-workflow-upgrade（提交 6f32e61）。目前没有继续做 Phase 2，也没有 push。")
    add_bullet(d, "**Phase 2（下一步）**：ToolGuard 工具白名单。给 ORDER/REFUND/MENU/URGE 专家发各自的工具钥匙，并在服务端 ToolRegistry 外面再拦一道，防止专家越权。")
    add_bullet(d, "**还没做、不要误以为做了的部分**：StateGraph 图编排（Phase 3）、MySQL checkpoint/断点续跑（Phase 4）、human_gate 人工介入（Phase 5）、节点级观测（Phase 6）、shadow/灰度（Phase 7）。")
    add_para(d, "如果继续，等你说一声再开始 Phase 2；每一步都按同样的方式：先改最小范围、再跑单测、再启动/冒烟、最后汇报结果。", size=10)
    add_callout(
        d,
        "最后一句大实话",
        [
            "这次通过证明的是“老功能零破坏 + 新接口接通”，不是“微服务化/生产级”。支付还是模拟支付，定时任务单实例，WebSocket 还是内存会话表，评测集是 225 题自建集；这些边界别写进简历的就别写。",
        ],
        fill=LIGHT_RED,
        accent="A33A3A",
    )
    save(d, OUT)
    print("SAVED", OUT)


if __name__ == "__main__":
    build()
