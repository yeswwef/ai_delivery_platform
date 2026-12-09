# sky-ai（AI 能力模块）

> 状态：规划中，**尚未加入父 `pom.xml`**，当前 Maven 构建不会编译本目录。

## 定位

把 AI 能力从业务里拆出来，避免 `sky-server` 变成“什么都往里塞”的巨石：

- 模型网关：DeepSeek/通义/OpenAI 兼容，超时、重试、降级、成本
- Prompt 与结构化输出
- RAG：文档解析、分块、embedding、Qdrant 检索、RRF、rerank
- Agent：工具注册、状态机、HITL 审批
- SSE 流式输出
- 评测与 Trace：黄金集、RAGAS、Langfuse/OTel

## 依赖边界

```text
sky-ai
 ├─ 依赖 sky-common（统一返回、异常、工具）
 ├─ 依赖 sky-pojo（DTO/VO，按需）
 ├─ 不依赖 sky-server 的 Controller
 └─ sky-server 依赖 sky-ai 的 Service/Facade
```

不能反向依赖，避免循环。

## 建议包结构

```text
com.sky.ai
├─ config/          # 模型、Qdrant、SSE 配置
├─ gateway/         # ChatModel 路由、重试、降级
├─ prompt/          # Prompt 模板与版本
├─ rag/             # 解析、分块、embedding、检索、rerank
├─ agent/           # 工具、状态机、审批
├─ trace/           # ai_trace / ai_run
└─ eval/            # 黄金集与离线评测
```

## 接入步骤（后续）

1. 新建 `sky-ai/pom.xml`，parent 指向 `sky-take-out/pom.xml`。
2. 在父 `pom.xml` 的 `<modules>` 增加 `<module>sky-ai</module>`。
3. `sky-server` 增加对 `sky-ai` 的依赖。
4. 加最小 `AiConfig` + 一个 `/api/v1/ai/health` 验证。
5. 再逐步接 RAG/Agent，不要一次性全量接入。

> 现在不要直接加 `<module>`，否则父工程会尝试编译一个没有完整 `pom.xml` 的目录。
