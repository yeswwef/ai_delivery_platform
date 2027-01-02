# 多 Agent 工作流升级 · Phase 4 完成记录

> 日期：2027-01-02
> 范围：Phase 4 Step1–Step5（V57 状态持久化、Repository、图节点 checkpoint、resume 接口与 CAS/幂等恢复、checkpoint 失败策略、僵尸 RUNNING 恢复扫描、测试/配置/报告）
> 基线：`feature/agent-workflow-upgrade`；Step4 提交 `d415735`（已合入 main 并推送）；Step5 为本次收尾

## 1. 一页结论

Phase 4 全部完成：

- **Step1 / Step2 / Step3 / Step4**：已在前序提交完成并验证（V57 四表、`WorkflowRepository`、节点级 checkpoint、`POST /user/ai/workflow/runs/{runId}/resume` + `If-Match`/版本校验 + CAS 抢占 + 终态幂等）。
- **Step5（本次）**：
  - 新增 `continue-on-checkpoint-fail` 配置（默认 `false`）：checkpoint 保存失败默认中止本节点并向上抛错（图编排回退 custom），不再“假装可恢复”；为 `true` 时记录 ERROR 并继续，node_run 写入错误原因。
  - 新增 `WorkflowRecoveryService`：应用启动（`ApplicationReadyEvent`）+ 定时扫描超过阈值的 `RUNNING` 记录，CAS 标记 `FAILED`，error 提示可从最近 checkpoint 手动恢复；不自动重跑、不删除 checkpoint。
  - 补充 `WorkflowRepository.listStaleRunningRuns` 包装与上限保护（1–500）。
  - 补充配置到 `application.yml`：`continue-on-checkpoint-fail: false`、`stale-timeout-seconds: 300`、`recovery-scan-enabled: true`、`recovery-scan-interval-ms: 60000`、`recovery-scan-initial-delay-ms: 15000`、`recovery-scan-limit: 100`。
  - 补充 8 个测试：CheckpointNode 失败策略 2 个、RecoveryService 4 个、Repository 清扫查询 1 个、既有用例同步调整。

**验证结果**：工作流相关单测 **47/47 通过**（0 failure / 0 error / 0 skipped）；打包成功（jar 124,622,046 字节）；8082 启动健康 UP（29.51s）；启动恢复扫描把 1 条超时 RUNNING 测试记录自动标记 FAILED；`/user/agent/collab` 图编排正常（3 专家、SUCCEEDED、6 checkpoints/6 node_run）；测试数据已清理，8082 已停止，8080 未动。

## 2. Phase 4 各项改动清单

| 步骤 | 内容 | 关键文件 |
|---|---|---|
| Step1 | V57 四表与实体/Mapper：`agent_workflow_run`、`agent_workflow_checkpoint`、`agent_workflow_node_run`、`agent_workflow_human_task`；临时库 `sky_v57_check` 验证 DDL | `sky-server/src/main/resources/db/migration/V57__agent_workflow_state.sql`、`com.sky.ai.workflow.entity.*`、`com.sky.ai.workflow.mapper.*` |
| Step2 | `WorkflowRepository`：run/checkpoint/node_run/finish/CAS/状态序列化；`linkCollabRun`；`listStaleRunningRuns` | `com.sky.ai.workflow.WorkflowRepository` |
| Step3 | 图节点接 checkpoint：`CheckpointNode`、`GraphStateAdapter`、7 个节点包装、`WorkflowEngineConfiguration` 注入 Repository | `com.sky.ai.workflow.graph.*` |
| Step4 | resume 与 CAS/幂等：`MultiAgentOrchestrator.resume`、`GraphMultiAgentOrchestrator.resume`、`WorkflowRepository.casResume`、`AgentWorkflowRunMapper.casResume`、`WorkflowResumeController`（`If-Match`/`expectedVersion`） | 同包及 `com.sky.ai.workflow.controller.WorkflowResumeController` |
| Step5 | checkpoint 失败策略、僵尸恢复扫描、配置与测试、报告 | `WorkflowProperties`、`CheckpointNode`、`WorkflowRecoveryService`、`application.yml`、`CheckpointNodeTest`、`WorkflowRecoveryServiceTest`、`WorkflowRepositoryTest` |

## 3. 本次 Step5 细节

### 3.1 checkpoint 失败策略

`WorkflowProperties.continueOnCheckpointFail`（默认 `false`），`application.yml` 同步：

- `false`：节点执行成功但 checkpoint 保存失败时，`node_run` 记 `FAILED`，错误记录 `checkpoint保存失败: ...`，向上抛异常；图编排捕获后把 workflow run 置失败并回退 custom，不会让调用方看到一个“成功但不可恢复”的结果。
- `true`：显式允许降级继续，记录 ERROR 日志，`node_run` 仍为 `SUCCESS` 但带 `checkpoint保存失败` 错误信息，工作流继续执行。适合明确接受不可恢复风险的场景，默认不建议打开。

### 3.2 僵尸 RUNNING 恢复扫描

`WorkflowRecoveryService`：

- 启动事件 `ApplicationReadyEvent` 立即扫描一次；之后按 `recovery-scan-interval-ms`（默认 60s，首次延迟 15s）定时扫描。
- 扫描条件：`status='RUNNING'` 且 `updated_at < now - stale-timeout-seconds`（默认 300s）。
- 对每条候选用 `casStatus(id, RUNNING, FAILED, STALE_ERROR)` 竞争更新；只有 CAS 成功才计数，因此不会覆盖同时被恢复成功的记录。
- `STALE_ERROR`：`恢复扫描：工作流执行超时或进程中断，已标记 FAILED；可从最近 checkpoint 手动恢复`。
- 不自动 resume、不删除 checkpoint；允许后续人工调用 `/user/ai/workflow/runs/{runId}/resume` 从最近 checkpoint 继续。
- 单次 limit 默认 100（上限 500）；定时任务和启动事件都捕获异常，扫描失败只记 WARN，不影响主服务启动。

### 3.3 单元测试（47/47）

| 测试类 | 数量 | 本次补充 |
|---|---:|---|
| MultiAgentServiceTest | 5 | — |
| CheckpointNodeTest | 5 | +2：默认失败中止、continue=true 继续 |
| GraphMultiAgentOrchestratorTest | 6 | — |
| WorkflowEngineConfigurationTest | 3 | — |
| WorkflowOrchestratorTest | 4 | — |
| WorkflowRepositoryTest | 10 | +1：`listStaleRunningRuns` 上限裁剪与 before 校验 |
| WorkflowToolGuardTest | 10 | — |
| WorkflowRecoveryServiceTest | 4 | 新增：超时/limit/成功计数/禁用/启动吞异常 |
| **合计** | **47** | |

### 3.4 运行时验证（8082，engine=graph）

1. 启动前在 `agent_workflow_run` 插入一条测试用旧数据：`status='RUNNING'`、`current_node='expert'`、`updated_at=now()-1h`、trace `wf-step5-recovery-test`。
2. 启动 8082（`--sky.ai.workflow.engine=graph --sky.ai.workflow.max-iterations=2`，dev profile，`DEEPSEEK_API_KEY` 从 `deploy/.env` 读取）：健康检查 `{"status":"UP"}`，启动耗时 29.51s。
3. 启动扫描结果：测试旧数据从 `RUNNING` 变为 `FAILED`（version=1），error 为恢复扫描文案（含“可从最近 checkpoint 手动恢复”）。
4. 正常请求验证：登录 demo → `POST /user/agent/collab` 返回 `code=1`，legacy id=221，旧 9 字段完整（`id/plan/agents/result/status/degraded/successCount/failedCount/attempts`），`status=SUCCEEDED`、3 专家成功。
5. 通过 `agent_collab_run_id=221` 关联查到 workflow run id=7：6 条 checkpoint（loadState1/plan2/expert3/compose4/validate5/end6），6 条 node_run 全部 `SUCCESS`。
6. 清理本次测试数据（workflow 四表 + `agent_collab_run` 221）后计数回到基线：workflow 四表 0，`agent_collab_run` 215（历史基线）；停止 8082，端口关闭；8080 未动。

> 备注：`/user/agent/collab` 的响应仍保持旧 9 字段；workflow run id/traceId 在数据库通过 `agent_collab_run_id` 关联，或在 resume 接口的响应中返回。这是为了兼容旧前端/旧调用方，不是回归。

### 3.5 证据文件

- 测试日志：`logs/phase4_step5_tests.log`
- 打包日志：`logs/phase4_step5_package.log`
- 启动日志：`logs/phase4_step5_8082.log`、`logs/phase4_step5_8082.err.log`
- 运行时输出：`logs/phase4_step5_runtime.out.txt`
- 运行时结果 JSON：`logs/phase4_step5_runtime_result.json`
- 运行时脚本：`logs/phase4_step5_runtime_test.py`
- Step4 证据：`logs/phase4_step4_runtime_result.json`、`logs/phase4_step4_runtime_test.py`

## 4. 配置与边界

- 默认引擎仍为 `custom`（`sky.ai.workflow.engine: custom`）；本功能只在 `engine=graph` 时使用，切换前需做灰度验证。
- 恢复扫描是单实例调度；多实例部署需要加分布式锁（如 ShedLock/Redis 锁）避免重复扫描，或改为每实例只扫描自己负责的 run。
- `continue-on-checkpoint-fail=true` 会失去节点级可恢复性，仅用于明确接受的降级场景。
- 失败/超时仍按现有机制回退 custom；不引入 MQ、Seata 或微服务拆分。
- V57 迁移未新增（Step5 只使用既有表和配置）；生产环境部署前按既有上架流程执行 Flyway。
- 225 题验收/回归在本轮未重新全跑（Step5 只改恢复扫描与 checkpoint 失败策略，不改变路由/RAG/回答内容）；已有基线为 acceptance 24/24、regression 200/200，后续阶段变更需再回归。

## 5. 下一步

- **Phase 5**：`human_gate` 落人工任务表、暂停/审批/拒绝/超时/重复 resume 幂等与审批页面（复用现有审批队列）。
- **Phase 6**：node_run 可观测、`traceId` 串联、失败节点定位与运营页。
- **Phase 7**：225 题/专项用例影子对比、灰度、回退演练。
