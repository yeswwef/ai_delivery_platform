# AI 数据层第四项与发票 FAQ 修复记录

> 日期：2026-12-28  
> 范围：LLM Judge 失败降级、多 Agent 重试/超时/降级（AI 数据层第 4 项）；7 道发票问题误转人工修复。  
> 提交：`d9e8b4c feat(ai): 完成AI数据层第四项与发票FAQ修复`，已推送 `origin main`。

## 1. LLM Judge：由 fail-open 改为 fail-closed + 规则兜底

修改文件：`sky-take-out/sky-server/src/main/java/com/sky/service/AiOpsService.java`

- `judge()` 返回明确状态：`PASS` / `FAIL`，以及判分不可用状态 `NO_CLIENT`、`DISABLED`、`UNAVAILABLE`、`EMPTY`、`UNPARSEABLE`、`ERROR`；仅明确以 `PASS`/`FAIL` 开头的回复才作为 LLM 判分结论，异常、空返回、非 PASS/FAIL 文本不再默认通过。
- `runEval()` 在 `judgeEnabled && !answerPoints.isEmpty()` 时调用 Judge（即使 `llmClient` 不存在也会进入规则兜底）；不再以 `llmClient != null` 作为前置条件。
- Judge 不可用时按确定性规则复核：意图、工具、关键词、质量关、答案非空全部通过则 `judgeStatus=RULE_PASS`，否则 `RULE_FAIL` 并写入失败原因；同时 `judgeSource=RULE_FALLBACK`、`needsReview=true`。
- 每条评测明细新增/保留字段：`judgeStatus`、`judgeSource`、`needsReview`、`judgeReason`；汇总新增 `judgeFallback`（走规则兜底数量）、`needsReview`（需人工复核数量）。

## 2. 多 Agent：重试、共享总时限、超时取消与优雅降级

修改文件：`sky-take-out/sky-server/src/main/java/com/sky/agent/service/MultiAgentService.java`

- 新增配置默认值：`sky.ai.multi-agent.max-attempts=2`（每个专家最多尝试次数）、`sky.ai.multi-agent.specialist-timeout-ms=30000`（所有专家共享的总时限，重试/退避计入总时限）。
- 专家执行记录 `status`、`attempts`、`error`；单专家失败时重试，重试间隔 100ms；超时后 `cancel(true)` 并记录 `TIMEOUT`。
- 汇总器仅在至少一个专家成功时调用；全部专家失败或汇总失败返回明确降级答案，不再展示伪成功。
- 运行状态与接口返回新增：`status=SUCCEEDED|DEGRADED`、`degraded`、`successCount`、`failedCount`、`attempts`。

## 3. 发票 FAQ 误转人工修复

- `sky-take-out/sky-server/src/main/java/com/sky/ai/router/AgentRouter.java`：在通用政策 FAQ 规则前增加显式发票规则：命中“发票/开票”且不是“拒绝开发票/拒绝开票/不给发票/不给开票”等投诉场景时，直接返回 `RAG/FAQ`（0.94），不走转人工。
- `sky-take-out/sky-server/src/main/java/com/sky/service/HandoffService.java`：从 `BOUNDARY_MARKERS` 移除过宽的“转人工处理”。此前知识库答案“只记录需求并转人工处理”会命中边界词，`autoHandoff` 建工单并将回答替换为转人工话术，导致发票题 `intent=handoff/tool=handoffToHuman`。

## 4. 验证结果

- 单元测试（JUnit5 + Mockito + ReflectionTestUtils，新增文件本地保留，但被 `sky-take-out/.gitignore` 的 `**/test/` 规则忽略，未入库）：
  - `AiOpsJudgeTest`：5 个用例全部通过（PASS/FAIL 严格前缀、空返回/异常/不可解析不默认通过、规则兜底通过/失败、`needsReview` 与汇总计数）。
  - `MultiAgentServiceTest`：5 个用例全部通过（正常成功、首次失败重试成功、超时快速返回、部分专家失败 DEGRADED、汇总器失败降级）。
  - 结果文件：`sky-take-out/sky-server/target/surefire-reports/` 对应报告均 `Tests run: 5, Failures: 0, Errors: 0`。
- 打包：`mvn -pl sky-server -am package -DskipTests` 通过；最新 jar `sky-server-1.0-SNAPSHOT.jar` 123,418,494 字节（15:25:58），包含第四项与发票修复。
- 发票修复回归：临时新包 8082 上跑 `split=regression`，runNo `EV20261228153016`，200/200 通过、score=100、avgLatencyMs=1046、耗时 214.8s、`failedCases=[]`；7 道发票题全部通过（intent=knowledge、tool=ragAnswer、无失败原因）。
- 新版验收：runNo `EV20261228151326`，acceptance 24/24 通过、score=100、avgLatencyMs=482；`judgeStatus=PASS×24`、`judgeSource=LLM×24`、`judgeFallback=0`、`needsReview=0`。
- 运行实例：8080 已用最新 jar 重启（PID 36644，`-Duser.timezone=Asia/Shanghai`，Flyway V55 已应用）；`/api/actuator/health` 返回 `{"status":"UP"}`；实际页面检查通过：商家端工作台、ops.html、rag-admin.html、copilot-admin.html、平台端工作台/人工客服、用户端 H5 均正常加载；登录 `store1admin`、`platform_admin` 成功。

## 5. 边界与后续

- 测试脚本在 `logs/`，未纳入仓库；新增单测被现有 `.gitignore` 忽略，如需入库需调整忽略规则或强制添加。
- Image/模板、多实例 WebSocket、审批队列等后续项仍按 README 待办推进；AI 数据层第 2 项（知识库按商户/门店隔离、有效期管理与内容扩充）仍待完成。
