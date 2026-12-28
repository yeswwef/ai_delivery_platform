# AI 数据层第 2 项：知识库按商户/门店隔离、有效期管理与内容扩充记录

日期：2026-12-28  
关联迁移：`V56__knowledge_scope_validity_content.sql`  
验证脚本：`logs/verify_rag_scope.py`、`logs/verify_rag_ui.py`

## 一、改造前的问题

1. 知识库文档与知识块只有 `store_id` 一个维度，没有商户 `merchant_id`、文档级有效期与文档级范围；上传接口只能上传全局知识（`store_id=0`）。
2. 检索时无法区分“平台全局 / 某商户 / 某门店”三层范围，服务端只按单个 `store_id` 或全局过滤。
3. `rag-admin.html` 没有商户/门店范围选择、有效期设置、改有效期入口，文档列表也不展示作用域与有效期；检索测试页对后端返回结构解析错误，看不到命中结果。
4. 知识库内容偏少（只有通用帮问），缺少菜品做法/食材、商户规则、门店特色与限时活动知识。

## 二、迁移 V56 做了什么

`sky-take-out/sky-server/src/main/resources/db/migration/V56__knowledge_scope_validity_content.sql`：

- `ai_knowledge_doc` 增加 `merchant_id`、`store_id`、`valid_from`、`valid_to` 与索引 `idx_doc_scope`。
- `ai_knowledge_chunk` 增加 `merchant_id` 与索引 `idx_chunk_scope`。
- 种子 5 篇文档（共 14 个知识块）：
  - `07_菜品做法与食材知识`（平台全局，6 块）
  - `08_金山蜀味牛蛙餐饮商户说明`（商户 1，2 块）
  - `09_台江鲜味食堂门店特色`（商户 8 / 门店 2，2 块）
  - `10_晨光咖啡农大店门店指南`（商户 2 / 门店 12，2 块）
  - `11_2026冬季活动公告`（平台全局，有效期 2026-12-20 ~ 2027-02-28，2 块）
- 新知识源文件：`rag_kb/07_菜品做法与食材知识.md`、`rag_kb/08_商家与门店知识.md`、`rag_kb/09_2026冬季活动公告.md`。
- 迁移后实际统计（重建索引后）：文档 13 篇、知识块 89 个（全局 83、商户级 2、门店级 4、已过期 0）。

## 三、后端代码改动

- 实体：`AiKnowledgeChunk` 增加 `merchantId`；`AiKnowledgeDoc` 增加 `merchantId/storeId/validFrom/validTo`。
- Mapper：`AiMapper` / `AiMapper.xml` 的查询与插入补齐商户/门店/有效期字段，新增文档与知识块有效期更新 SQL；`MerchantMapper` 新增 `listAllOptions()` 供平台端下拉选择商户。
- `RagDocService`：
  - 上传支持 `merchantId/storeId/validFrom/validTo`；只选门店时自动从门店反查所属商户并校验归属；商户与门店不匹配会拒绝。
  - 新增 `options()` 返回商户/门店选项；新增 `updateValidity()` 修改文档及其知识块有效期；校验 `validFrom <= validTo`。
  - 写库后 `ragRetriever.load()` 重载索引。
- `RagRetriever`：
  - 新增 `visibleChunks(storeId)` 统一可见性规则：平台全局知识对全部门店可见；商户级知识仅该商户旗下门店可见；门店级知识仅指定门店可见；无门店上下文只返回全局知识；同时过滤不在有效期内的文档/知识块。
  - 检索、统计均使用该规则；统计增加 `globalChunks/merchantChunks/storeChunks/expiredChunks`。
- `AiServiceImpl.rankChunks` 的关键词兜底 `keywordRank` 改用 `visibleChunks(storeId)`，避免兜底链路泄露其他商户/门店知识。
- 向量元数据（`SpringAiVectorStore`）写入 `merchantId/storeId` 便于追踪。
- `AdminRagController`（platform:cross-store 权限）：
  - `POST /admin/rag/docs` 支持 `merchantId/storeId/validFrom/validTo` 参数；
  - 新增 `GET /admin/rag/options`；
  - 新增 `PUT /admin/rag/docs/{id}/validity`；
  - `POST /admin/rag/search` 支持 `storeId` 并返回作用域与有效期字段；
  - 解析 `yyyy-MM-dd HH:mm:ss`、`yyyy-MM-dd` 与 `HH:mm`。

## 四、前端知识库管理页

文件：`fly_takeout/nginx-1.20.2/html/sky/rag-admin.html`

- 上传表单增加“商户/门店/有效期”选择：不选为平台全局，选商户为商户级，同时选商户与门店为门店级。
- 文档列表增加“适用范围、有效期、状态、改有效期、删除”；支持查看文档知识块范围与有效期。
- 检索测试增加作用域下拉（全局或具体门店），修复后端 `hits` 解析与分数展示。
- 概览卡片展示知识块、文档数、向量维度与作用域统计。

## 五、验证结果（2026-12-28）

### 后端/API

- 构建：`mvn -f sky-take-out/pom.xml -pl sky-server -am compile -DskipTests` 通过；`mvn -pl sky-server -am package -DskipTests` 打包成功。
- 新包重启 8080（PID 32780），Flyway 成功执行 V56，`/api/actuator/health` = UP；重建索引耗时约 5.7 秒：total 89、rebuilt 16、skipped 73、embedded 89、model mxbai-embed-large、dimension 1024。
- `logs/verify_rag_scope.py` 共 32 项全部通过，覆盖：
  - options 返回 10 个商户、10 个门店；
  - 全局菜品知识在 store1 与 storeId=0 可见；
  - 台江门店文档仅在 storeId=2 可见（store1/store0/store12 不可见）；
  - 晨光咖啡门店文档仅在 storeId=12 可见（store13/store1/store0 不可见）；
  - 金山商户级文档仅在 storeId=1 可见（store2/store12/store0 不可见）；
  - 冬季活动公告初始可检索；把有效期改为 2025 过期后不可见；恢复后重新可见；
  - 上传临时门店文档（storeId=2）自动得到 merchantId=8，仅 storeId=2 可检索；商户/门店不匹配被拒绝；开始晚于结束被拒绝；过期后隐藏；删除后文档数回到 13；
  - store1admin 访问 `/api/rag/stats` 返回 403（无 `platform:cross-store` 权限）。
- 输出文件：`logs/verify_rag_scope.out.txt`。

### 页面（无头浏览器）

- `logs/verify_rag_ui.py` 通过：页面加载成功；作用域统计显示“全局 83 · 商户级 2 · 门店级 4 · 已过期 0”；商户下拉 11 个选项；选择商户 8 后门店下拉出现“门店#2 台江鲜味食堂”；检索 `storeId=2` 命中 `09_台江鲜味食堂门店特色`，切到 `storeId=1` 不再命中；文档列表显示范围/有效期。
- 截图：`logs/rag_ui_scope.png`。

## 六、边界与后续

- 现有旧知识块默认属于平台全局（`merchant_id=0/store_id=0`），不会影响已有门店检索。
- 有效期在检索时过滤，不依赖定时任务清理过期数据；需要立即生效时上传/修改有效期会重载 Retriever。
- 知识内容仍需持续补充：可继续为其他门店补门店文档，并为菜品食材/做法维护更完整的运营知识；知识库后台已具备门店/商户级维护能力。
- 本次改动未提交敏感凭据；知识来源文件仅包含演示业务数据。
