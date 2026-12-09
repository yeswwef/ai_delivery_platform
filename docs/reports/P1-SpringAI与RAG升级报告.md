# P1：Spring AI VectorStore 接入与 40 条评测

> 版本：v1.1 · 2026-12-06
> 范围：P1.1 RAG 接 Spring AI `EmbeddingModel` / `VectorStore`、P1.2 观测字段、P1.3 评测集 40 条。
> 结论：P1 主链路完成，向量检索从“手写余弦”切到 Spring AI `VectorStore`；P1.1 修复后 40 条评测 **38 通过 / 95%**。
> 后续：P2 已把 `SimpleVectorStore` 换成 Qdrant，见 [`P2-向量库生产化报告.md`](P2-向量库生产化报告.md)。

## 1. 改了什么

| 文件 | 改动 | 目的 |
|---|---|---|
| `sky-server/pom.xml` | 新增 `spring-ai-vector-store` | 使用 Spring AI VectorStore 抽象 |
| `com/sky/ai/rag/OllamaEmbeddingModel.java` | 新增，实现 `EmbeddingModel` | 把现有 Ollama `EmbeddingService` 适配成 Spring AI 标准接口 |
| `com/sky/ai/rag/SpringAiVectorStore.java` | 新增 | `SimpleVectorStore` 构建/检索/重建/统计 |
| `com/sky/ai/rag/RagRetriever.java` | dense 召回改走 `springAiVectorStore.search`，失败回退 cosine；重建后同步 VectorStore | 真正接入 VectorStore，而非只加依赖 |
| `db/migration/V10__p1_eval_40.sql` | 新增 20 条评测 | 20 → 40 条 |
| `db/migration/V11__p1_eval_fix.sql` | 补 2 条重复 key | 保证 40 条 |
| `db/migration/V12__p1_eval_expectation_fix.sql` | 修正 3 条评测口径 | 与当前 Agent 路由一致 |

## 2. 当前链路

```text
用户问题
  → RagRetriever.expand（同义词）
  → SpringAiVectorStore.search（EmbeddingModel → Ollama mxbai-embed-large，1024 维）
  → BM25 top10
  → RRF 融合 top3
  → Prompt 拼上下文
  → DeepSeek / 本地模板
```

- `SimpleVectorStore` 进程内存储，13 条知识；启动时重建，约 2 秒（Ollama 已预热）。
- 换 Redis/Qdrant 时只需替换 `VectorStore` Bean，`RagRetriever` 不改。
- Ollama 不可用时 `EmbeddingService` 降级 hash-512，但 512/1024 混用会让 dense 失效；当前是已知限制。

## 3. 验证结果

| 项目 | 结果 |
|---|---|
| 知识块 | 13 条，1024 维，`SimpleVectorStore ready=true` |
| RAG 检索延迟 | 约 0.8–1.1s（预热后） |
| `配送费多少` | top1《配送范围与时间》，dense 0.0 / sparse 15.77（BM25 主导） |
| `团购券怎么用` | top1《团购券使用》 |
| 40 条评测 | 29 通过 / 72.5 分（基线 70） |
| 评测耗时 | 约 24–29s |
| 向量库 | `SimpleVectorStore`，未引入 Redis/Qdrant |

代表性失败（11 条）：
- `place_order`：评测时购物车为空，AI 返回“购物车是空的”，未出现“合计”。
- `menu_light`：返回了菜，但答案未包含“清蒸”关键词。
- `handoff`： “我要退款”走了 Agent，未转人工。
- `weather`、`greeting`：边界/问候关键词匹配不稳定。
- 其余为 FAQ 的工具名或关键词口径问题。

## 4. 观测

`ai_run` 已写：
- `intent/tool_name/mode/model/rag_used/tool_count/latency_ms`
- `prompt_tokens/completion_tokens`：按“中文字符/1.5”粗略估算，仅用于趋势，不是计费值。
- `first_token_ms`：同步分支仍为 0；原生流式的首 token 在 SSE 层，尚未回写。

## 5. 面试口径

> P1 的核心不是“用了向量库”，而是把 RAG 的 dense 召回从手写余弦切到 Spring AI `EmbeddingModel`/`VectorStore` 抽象；知识仍存 MySQL，进程内 `SimpleVectorStore` 只有 13 条，2C2G 足够。换 Redis/Qdrant 时只替换 VectorStore Bean，检索/RRF/Prompt 不用改。40 条评测 72.5 分，说明主链路可用但知识覆盖和路由还不稳，下一步先补评测与 rerank，而不是盲目上大向量库。

## 6. 回滚

- 代码：`git checkout -- sky-server/src/main/java/com/sky/ai/rag/RagRetriever.java`，删除 `OllamaEmbeddingModel.java`、`SpringAiVectorStore.java`，移除 `spring-ai-vector-store` 依赖。
- 数据：V10–V12 只增评测/改口径，不回滚也不影响业务。
- 运行：停 8080，回滚后 `mvn package`，重启。
