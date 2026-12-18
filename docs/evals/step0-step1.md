# Step 0 + Step 1 执行记录

## Step 0 基线

- 黄金集：`docs/evals/router-golden-50.json`
- 基线结果：`docs/evals/router-baseline.json`
- 重跑脚本：`docs/evals/run_baseline.py`
- 说明：`docs/evals/README.md`

结果：

```text
50 条请求全部 HTTP 200
当前分支映射与期望 Route 匹配：33/50 = 66.0%
平均延迟：1850ms
P95：4353ms
最大：5318ms
```

主要错位：

```text
WORKFLOW → TOOL      5
CLARIFY  → HANDOFF/TOOL/RAG 5
TOOL     → CLARIFY   2
```

说明：这是“现有 intent 顺序分支”映射到 Route 的基线，不是产品准确率；它证明现有链路没有显式路由，复杂任务/澄清/转人工边界不稳定。

## Step 1 字段与开关

新增：

```text
V37__ai_router_trace.sql
ai_run.route / route_confidence / handler / route_reason
AiRun 实体字段
AiOpsMapper 插入/查询字段
AiRouterProperties
application-dev.yml 的 sky.ai.router
```

当前：

```text
Flyway 37 已执行
ai_run 新字段存在
route/handler 为 null（Step 2 才写入）
旧问答链路行为不变
后端 8080 PID 30980
```

配置默认：

```yaml
sky:
  ai:
    router:
      enabled: false
      shadow: true
      confidence-threshold: 0.75
      llm-fallback: true
```

没有启用 Router，也没有切换任何回答路径；Step 1 只完成“可记录、可灰度”的基础设施。
