# 多 Agent 复合问题路由优化 — Step6 测试与验收报告

- 日期：2027-01-02
- 范围：Step6 测试、225 回归、验收矩阵、custom/graph 双引擎、性能与降级
- 环境：Spring Boot 3.5.15 / Java 17 / Sky AI Router / MySQL 192.168.40.133 / Ops 8080
- 代码：`D:\ai_delivery_platform\sky-take-out`

## 1. 结论

Step6 的**代码与路由测试已完成**，225 题全部通过，7 条验收矩阵的路由全部符合预期。

但有一个必须如实说明的环境阻塞：

> 当前进程使用的 LLM Key 仍是占位值，实际 LLM 调用为 0。  
> 因此 225/225 证明的是“路由 + 知识库/工具/确定性兜底”的结果，**不能证明真实 LLM 专家已经打通**。

7 条验收中，第 2、5 条进入 WORKFLOW 且领域/角色正确，但专家内容因为 Key 占位降级为兜底话术；其余 5 条内容通过。

## 2. 自动化测试

```text
mvn test
Tests run: 81, Failures: 0, Errors: 0, Skipped: 4
```

新增/重点覆盖：

- `DomainExtractorTest`：POLICY、ORDER、MENU、STORE、KNOWLEDGE、REFUND 及多领域合并；
- `AgentRouterTest`：门店/菜单/追问/多领域优先级与安全边界；
- `MultiAgentServiceTest`：STORE、KNOWLEDGE 角色与新领域；
- `WorkflowToolGuardTest`：STORE/KNOWLEDGE 工具白名单；
- `GraphMultiAgentOrchestratorTest`：graph 图节点、领域透传；
- `WorkflowOrchestratorTest`：custom 引擎 4 个场景。

`RedisTest` 为历史测试，与当前 Mock/真实 LLM 环境无关，保持 `@Disabled`，共 4 个 skipped。

## 3. 225 全量回归

| 批次 | 用例数 | 通过 | 分数 |
|---|---:|---:|---:|
| regression | 200 | 200 | 100 |
| acceptance | 24 | 24 | 100 |
| online | 1 | 1 | 100 |
| 合计 | 225 | 225 | 100 |

本次结果：

```text
EV20270102210419  225 / 225  100%
```

201 口径（regression 200 + online 1）：

```text
201 / 201 = 100%
```

历史 6×20 复测：

```text
120 / 120 = 100%
```

## 4. 7 条验收矩阵

| # | 用户输入 | 路由/Handlers | 结果 | 备注 |
|---|---|---|---|---|
| 1 | 配送费怎么算的 | RAG | 通过 | 返回门店配送费规则，未误升 WORKFLOW |
| 2 | 配送费怎么算，再推荐门店和菜 | WORKFLOW / POLICY+STORE+MENU | 路由通过 | 专家内容降级（Key 占位） |
| 3 | 有别的门店推荐吗 | TOOL / STORE_LIST | 通过 | 返回门店列表，不返回菜品 |
| 4 | 有别的菜吗 | TOOL / MENU | 通过 | 不会误落 CLARIFY |
| 5 | 查昨天订单并推荐不辣菜 | WORKFLOW / ORDER+MENU | 路由通过 | 专家内容降级（Key 占位） |
| 6 | 你是什么 AI / 你好 / 角色链路 | DIRECT / META | 通过 | 不暴露未配置 Key，按真实路由回答 |
| 7 | 退款一直不到账 | HANDOFF / 售后 | 通过 | 安全规则优先 |

7 条逐条实测数据见 `docs/reports/step6-backend.log` 与 `ai_run` 表。

## 5. custom / graph 双引擎接口验证

### custom

- 后端：8080；
- 代表用例：`查门店地址和退款规则`；
- 结果：`route=WORKFLOW`，`handler=WorkflowHandler`，`roles=[STORE, KNOWLEDGE]`。

### graph

- 单独启动：`--server.port=8082 --sky.ai.workflow.engine=graph`；
- 代表用例：
  - `查门店地址和退款规则` → `route=WORKFLOW`，日志 `GraphMultiAgentOrchestrator graph workflow completed ... status=DEGRADED`；
  - `配送费...推荐门店和菜` → `route=WORKFLOW`，`roles=[MENU, STORE, KNOWLEDGE]`，graph 路径执行。
- 结论：graph 图节点、领域透传和降级路径可运行；因 LLM Key 占位，专家内容为 DEGRADED。
- 验证进程已停止：8082 不再监听。

## 6. 性能与观测

- 225 全量：约 4 分 11 秒；
- 6×20：约 10.9–13.8 秒；
- Ops Router 窗口（最近 1000 条）：
  - P95 ≈ 1218 ms；
  - LLM 实际调用：0（Key 占位）；
  - fallback / 确定性回答同时存在；
- `routerReport` 已加入：`p95Ms`、`llmCalls`、`fallbackCalls`、`workflowCalls`、`degraded`；
- 统计窗口已限制为 1000 条，避免此前 225×10000 的放大。

## 7. 已知限制

1. **LLM Key 阻塞**：必须设置真实 `DEEPSEEK_API_KEY`，并同时传给：
   - `sky.ai.api-key`
   - `spring.ai.openai.api-key`
2. 验收 #2、#5 目前只能证明 WORKFLOW 路由与领域/角色，不能证明真实专家答案。
3. 225 的 100% 是在“路由 + 规则/工具/兜底”下取得的；真实 LLM 结果需重新跑一轮。
4. `RedisTest` 4 个历史测试仍 disabled。
5. graph 和 custom 在 Key 占位时都会 DEGRADED，降级行为符合预期，但不是最终生产效果。

## 8. Step6 结论

- 测试代码、领域规则、STORE/KNOWLEDGE 专家、ToolGuard、custom/graph 双引擎、225 回归、7 条验收矩阵、性能与统计均已完成。
- **Step6 可以标记为“路由与工程验收完成”**。
- **Step6 不能标记为“真实 LLM 多 Agent 生产验收完成”**，因为 Key 占位，LLM 专家未真正返回。

## 9. 下一步（Step7）

- 配置真实 LLM Key 后重跑 7 条与 225；
- 增加 multi-intent / LLM 多标签 shadow 开关与灰度；
- 保留 custom 兜底、graph 降级、单领域回退开关；
- 补 Ops 的领域覆盖失败率与 verifier 统计；
- 收敛 `chatLegacy`，place-order 继续只出确认卡。
