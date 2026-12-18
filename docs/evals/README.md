# Router Step 0 / Step 1

## Step 0：黄金集与基线

- `router-golden-50.json`：50 条问题，人工标注 `expectedRoute / expectedIntent`。
- `router-baseline.json`：改造前实际结果，包含 `intent / aiIntent / mode / tools / latency / answer`。
- `run_baseline.py`：重跑脚本。

本次基线：

```text
50 条全部 HTTP 200
当前分支与期望 Route 匹配：33 / 50 = 66.0%
平均耗时：1850ms
P95：4353ms
最大：5318ms
```

主要偏差：

```text
WORKFLOW -> TOOL：5 条（复杂任务被直接当工具）
CLARIFY  -> HANDOFF/TOOL/RAG：5 条
TOOL     -> CLARIFY：2 条
```

说明现有按 `intent` 顺序分支的链路，确实存在“该规划却直接查、该追问却转人工”的问题。

## Step 1：Route 字段与开关

已完成：

```text
V37__ai_router_trace.sql
ai_run.route / route_confidence / handler / route_reason
AiRun 实体字段
AiOpsMapper 插入/查询字段
AiRouterProperties（sky.ai.router）
application-dev.yml 灰度配置
```

当前后端：

```text
Flyway 37
ai_run.route/handler 为 null
旧链路回答不变
```

开关默认关闭：

```yaml
sky.ai.router.enabled: false
sky.ai.router.shadow: true
```

Step 2 才实现 `AgentRouter` 并开始影子模式；Step 1 不改变任何问答行为。

## 重跑基线

```powershell
python docs/evals/run_baseline.py
```

需要后端 8080、演示账号 `demo / 123456`。
