# 多 Agent 工作流升级 Phase 0：SAA Graph 可行性 PoC 结论

> 日期：2027-01-01  
> 分支：`feature/agent-workflow-upgrade`  
> 基线提交：`c675e9d docs: 补充微服务升级报告与P0验收记录`  
> 范围：只验证 Spring AI Alibaba Graph 与项目现有 Spring Boot / Spring AI 版本的兼容性，**未修改主工程 `sky-take-out` 的依赖和业务代码**

## 1. 结论

**Phase 0 验收通过，建议进入 Phase 1，选用方案 A：Spring AI Alibaba Graph。**

- 在独立 PoC 工程 `poc/agent-workflow-graph-poc` 中，使用项目真实版本组合：
  - Spring Boot `3.5.15`
  - Spring AI BOM `1.1.8`
  - Spring AI Alibaba Graph Core `1.1.2.2`
- `mvn test` 全部通过：**2 个测试，0 失败，0 错误，0 跳过**。
- 已验证：状态图编译、并行节点、`AppendStrategy` Reducer、条件边双向路由、`MemorySaver` + `interruptBefore("compose")` 暂停、重启/恢复（resume）接口。
- 期间无死循环，无需回退方案 B。

## 2. 基线记录（改动前）

| 项目 | 结果 |
|---|---|
| 分支 | main → `feature/agent-workflow-upgrade` |
| 基线 225 题分层评测 | 在线 `EV20261229182959` 1/1；验收 `EV20261229183038` 24/24；回归 `EV20261229183401` 200/200（来源 `logs/eval_new_*.json`） |
| 端口 | 检查时 80 / 8080 / 8082 均无监听 |
| Flyway | V56（Phase 0 未新增迁移） |

## 3. 依赖版本验证

执行：

```powershell
mvn -f poc\agent-workflow-graph-poc\pom.xml dependency:tree "-Dincludes=org.springframework.ai:*,com.alibaba.cloud.ai:*,io.projectreactor:reactor-core,com.fasterxml.jackson.core:jackson-databind"
```

关键输出：

```text
com.alibaba.cloud.ai:spring-ai-alibaba-graph-core:jar:1.1.2.2:compile
+- com.fasterxml.jackson.core:jackson-databind:jar:2.21.4:compile
+- io.projectreactor:reactor-core:jar:3.7.19:compile
+- org.springframework.ai:spring-ai-commons:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-rag:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-retry:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-autoconfigure-retry:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-deepseek:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-zhipuai:jar:1.1.8:compile
+- org.springframework.ai:spring-ai-client-chat:jar:1.1.8:compile
```

结论：把 `spring-ai-bom:1.1.8` 放在 PoC 的 `dependencyManagement` 中，可将 graph-core 传递的 Spring AI 依赖统一覆盖为 `1.1.8`，未出现 1.1.2 与 1.1.8 混用。

### 版本风险说明

官方版本对齐表显示：Spring AI Alibaba `1.1.2.2` 发布时对齐的是 Spring AI `1.1.2`、Spring Boot `3.5.8 / 3.5.10`（[版本与依赖](https://java2ai.com/docs/1.x/versions/)；artifact 版本见 [Maven Central](https://central.sonatype.com/artifact/com.alibaba.cloud.ai/spring-ai-alibaba-graph-core/versions)）。

本项目的 Spring AI `1.1.8` / Spring Boot `3.5.15` 较新，因此本次 PoC 意义就是验证“forced-aligned”组合在独立环境中可用。当前结果：

- 编译、测试、并行、条件边、MemorySaver 中断恢复均通过；
- 仍需在 Phase 1/3 把依赖正式接入 `sky-take-out` 后，再跑一次完整后端编译和 225 题回归，确认没有隐藏的自动配置/Bean 冲突。

## 4. PoC 内容与验收结果

测试类：`poc/agent-workflow-graph-poc/src/test/java/com/sky/poc/workflow/WorkflowGraphPocTest.java`

### 测试 1：并行 + Reducer + 条件边双向路由

- 图结构：`START → plan → (order ∥ refund) → compose → 条件边(human / normal) → END`
- 状态策略：`results` 用 `AppendStrategy`，`answer` / `needHuman` / `query` 用 `ReplaceStrategy`
- 结果：
  - `query="human: refund status"` 时 `results` 同时包含 `PLAN`、`ORDER:human: refund status`、`REFUND`，路由到 `human`，`answer=human-required`；
  - `query="normal question"` 时路由到 `normal`，`answer=normal-route`。

### 测试 2：Checkpoint / 中断 / 恢复接口

- 编译配置：`recursionLimit(12)`、`interruptBefore("compose")`、`MemorySaver`
- 实际调用：
  - 第一次 `invoke` 在 `compose` 前暂停，返回状态包含 `results=[PLAN, ORDER:human: refund, REFUND]`；
  - `compiled.getState(runConfig)` 返回 `next=compose`，确有 checkpoint；
  - 第二次 `RunnableConfig.builder().threadId(...).resume()` 恢复后继续执行 `compose → 条件边 → human`，`answer=human-required`。

## 5. 可复现命令

```powershell
# 在 D:\ai_delivery_platform 下
mvn -f poc\agent-workflow-graph-poc\pom.xml test -DskipTests=false
```

结果日志：`logs\poc_agent_graph_test.log`

关键日志：

```text
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
INTERRUPT_PAUSED=... results=[PLAN, ORDER:human: refund, REFUND], query=human: refund
INTERRUPT_SNAPSHOT_NEXT=compose
INTERRUPT_RESUMED=... answer=human-required ...
```

## 6. 产出文件

- `poc/agent-workflow-graph-poc/pom.xml`
- `poc/agent-workflow-graph-poc/src/test/java/com/sky/poc/workflow/WorkflowGraphPocTest.java`
- `docs/reports/工作流升级PoC结论.md`
- `logs/poc_agent_graph_test.log`（本地日志，未纳入版本控制）

## 7. 决定与下一步

**结论：采用方案 A，SAA Graph 作为 WORKFLOW 新引擎；`custom` 继续作为默认引擎和兜底。**

下一步进入 **Phase 1：编排接口抽象 + 统一 State**：

1. 新建 `com.sky.ai.workflow` 包（接口、State、Result、配置属性）；
2. 将现有 `MultiAgentService` 包装为 `CustomMultiAgentOrchestrator`；
3. 让 `WorkflowHandler` 只依赖 `MultiAgentOrchestrator` 接口；
4. 增加 `sky.ai.workflow.engine=custom|graph` 配置，默认 `custom`；
5. 保持现有 `/user/agent/collab` 输出结构不变；
6. 完成 `mvn -pl sky-server -am compile -DskipTests` 与现有单测/225 题基线抽查。

按计划，Phase 1 完成后再停下来向你汇报改动清单、验证命令和验收结果。
