# Step7 多标签灰度与影子验收

日期：2027-01-02  
目标：把 Router 的开关、多标签识别、影子对比和回退能力做成配置化，默认不影响 225 回归。

## 1. 实现内容

### 1.1 多意图开关

`sky.ai.router.multi-intent`

- `enabled=true`：允许把跨领域问题路由到 `WORKFLOW`；
- `shadow=true`：只记录候选多意图路由，实际路由不变；
- 默认：`enabled=true`、`shadow=false`。

### 1.2 LLM 多标签

`sky.ai.router.llm-multi-label`

- `enabled=false`：不调用 LLM 做标签识别；
- `enabled=true`：规则漏判时由 LLM 输出领域标签；
- `shadow=true`：只记录结果，不改变真实路由；
- 默认：`enabled=false`、`shadow=false`。

### 1.3 影子字段

`ai_run` 新增：

```sql
shadow_route
shadow_domains
shadow_diff
```

迁移：

```text
V58__ai_router_shadow.sql
```

### 1.4 Ops 展示

`/admin/ai/ops/router-report` 新增：

- `shadowTotal`
- `shadowSame`
- `shadowDiff`
- `shadowRouteStats`
- `multiIntentEnabled`
- `multiIntentShadow`
- `llmMultiLabelEnabled`

`ops.html` 增加影子样本、影子一致、影子差异、多意图候选及三个开关状态。

## 2. 验证结果

### 2.1 单元测试

```text
Tests run: 77
Failures: 0
Errors: 0
Skipped: 4   # Redis 历史集成测试
```

### 2.2 多意图影子验证

启动参数：

```text
--sky.ai.router.multi-intent.shadow=true
```

请求：

```text
查一下门店地址和退款规则
```

结果：

```text
实际路由：TOOL / getStoreInfo
影子路由：WORKFLOW
影子领域：STORE,POLICY
影子差异：domains=[STORE, POLICY] roles=[STORE, KNOWLEDGE]
```

Ops 报告：

```text
shadowTotal=1
shadowSame=0
shadowDiff=1
shadowRouteStats={WORKFLOW:1}
```

说明：影子模式只记录，没有改变实际回答。

### 2.3 默认配置回归

切回：

```text
multi-intent.enabled=true
multi-intent.shadow=false
llm-multi-label.enabled=false
```

225 全量：

```text
EV20270102220531
225 / 225 = 100%
```

其中 201 口径：

```text
200 regression + 1 online = 201 / 201
```

## 3. 开关与回退

| 场景 | 配置 |
|---|---|
| 关闭多领域路由 | `multi-intent.enabled=false` |
| 只看候选，不改路由 | `multi-intent.shadow=true` |
| 启用 LLM 多标签但只观察 | `llm-multi-label.enabled=true` + `shadow=true` |
| 完全关闭 LLM 多标签 | `llm-multi-label.enabled=false` |
| 单 Route 回退 | `routes.direct/rag/tool/workflow/clarify/handoff=false` |
| 整体回退旧链路 | `sky.ai.router.enabled=false` |

## 4. 当前限制

- LLM 多标签代码与配置开关已实现，但本轮没有开启真实 LLM 多标签压测；默认关闭，避免额外模型调用和误路由。
- 影子统计目前只有 1 条验证样本，Ops 页面会随真实流量增长；此时不能把 1/1 当成效果结论。
- 225 回归是默认配置（规则多意图开启、shadow 关闭、LLM 多标签关闭）的结果。
- `place-order` 仍只返回确认卡，不直接写库。

## 5. 结论

Step7 已完成：

- 多意图有独立开关和影子模式；
- LLM 多标签有独立开关和影子开关；
- 影子结果落库并在 Ops 展示；
- 验证影子差异后切回默认配置，225/225 通过；
- 任一路由/整条 Router 均可配置回退。
