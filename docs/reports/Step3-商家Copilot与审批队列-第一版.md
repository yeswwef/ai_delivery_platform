# Step 3 第一版 · 商家 Copilot 与 AI 写操作审批队列

> 日期：2026-12-18 ｜ 状态：第一版已完成并验证（临时后端端口 8081 验证通过；用户本机 8080 需重启后端加载新代码）

## 1. 交付范围

| 模块 | 状态 | 说明 |
|---|---|---|
| 权限迁移 | ✅ | `V45__copilot_and_approval_permissions.sql`：`copilot:read`、`approval:manage` 授予 PLATFORM_ADMIN / MERCHANT_OWNER / STORE_MANAGER（V44 已被密码哈希占用，编号顺延到 V45） |
| 商家 Copilot 只读接口 | ✅ | `GET /admin/copilot/brief?days=7`、`/menu-advice?days=7`、`/review-insights`、`/campaign-advice?days=7` |
| AI 写操作审批队列 | ✅ | `GET /admin/ai/ops/approvals?status=PENDING`、`POST .../{id}/approve`、`POST .../{id}/reject`（复用 AgentRun / AgentApproval） |
| 前端 AI 参谋页 | ✅ | `fly_takeout/nginx-1.20.2/html/sky/copilot-admin.html`（四卡片，支持 days 切换） |
| 运营台待审批区 | ✅ | `ops.html` 新增「AI 写操作待审批」表格，通过/驳回按钮 |
| 商家端菜单入口 | ✅ | 重建工程 `merchant-admin-rebuilt` 新增 `AI 参谋` 路由（iframe 嵌入），已构建并部署到 `html/sky` |

## 2. 后端改动

### 2.1 新增文件
- `sky-take-out/sky-server/src/main/java/com/sky/mapper/CopilotMapper.java`：全部注解 SQL，确定性统计（订单汇总、菜品销量、评价统计、差评标签/最近差评、启用券模板、菜品/套餐上下架计数）；支持 `storeId` 过滤。
- `sky-take-out/sky-server/src/main/java/com/sky/service/MerchantCopilotService.java` 与 `.../service/impl/MerchantCopilotServiceImpl.java`：四个方法；数字全部来自 Mapper/ReportMapper；LLM（`LlmClient.chat`）只根据事实生成 3–5 条建议，失败/无 Key 时回退模板（返回 `llmUsed`）；返回结果经 `AnswerSanitizer`。
- `sky-take-out/sky-server/src/main/java/com/sky/controller/admin/MerchantCopilotController.java`：`@RequestMapping("/admin/copilot")`，类级 `@RequirePermission("copilot:read")`。
- `sky-take-out/sky-server/src/main/java/com/sky/controller/admin/AgentApprovalAdminController.java`：`@RequestMapping("/admin/ai/ops/approvals")`，类级 `@RequirePermission("approval:manage")`；列表 + approve/reject；操作前后写 `audit_log`（`APPROVAL_APPROVE` / `APPROVAL_REJECT`，`BEFORE` / `SUCCESS` / `FAIL`）。

### 2.2 修改文件
- `AgentRunMapper.java`：新增 `listRunsByStatus`。
- `AgentService.java` / `AgentServiceImpl.java`：新增 `listApprovalRuns(status)`、`approveByAdmin(...)`、`rejectByAdmin(...)`；原用户 `approve(userId, id)` 保留并委托内部 `doApprove(...)`；驳回写 `AgentApproval(REJECT)`、run 状态 `REJECTED`、`resultSummary="审批驳回：..."`、不执行任何步骤；通过执行 run 内待执行步骤（`executeOnce`），状态置 `SUCCEEDED`。
- `AgentApprovalAdminController` 的审批人名称：请求体 `approverName` → 当前员工姓名 → `管理员`。

### 2.3 权限与数据范围
- 平台管理员（PLATFORM_ADMIN）/ 店主（MERCHANT_OWNER）在 Copilot 中看全部门店；店长（STORE_MANAGER）只看本门店（复用报表侧 `scopedStoreId` 口径）。

## 3. 前端改动
- 新增 `copilot-admin.html`：经营简报（订单/GMV/完成率/客单价/状态计数、热销 Top、零销量在售菜、评价概况、AI 建议）、菜单建议（上下架计数 + 菜品销量表 + AI 建议）、评价洞察（评分统计、差评标签、最近差评、AI 建议）、活动建议（有效订单/GMV/客单价、启用券模板表、AI 建议）；`/api` 前缀 + cookie token。
- `ops.html`：顶栏加「AI 参谋」；新增待审批卡片（`#id / 时间 / 任务 / 意图 / 状态 / 通过·驳回`），初始化自动加载。
- `merchant-admin-rebuilt`：新增 `src/views/copilot/index.ts`（iframe 包装）和 `router.ts` 的 `copilot` 路由（标题「AI 参谋」，图标 icon-statistics）；`dev-public/copilot-admin.html` 同步；`npm run build` 成功并 `xcopy` 部署至 `html/sky`，`deploy-index.html` 覆盖 `index.html`。

## 4. 验证记录（临时后端 8081 + 测试代理 8082，未动用户 8080）

| 验证项 | 结果 |
|---|---|
| Flyway V45 | `version=45, success=1`；`sys_role_permission` 三个角色均有 `copilot:read`、`approval:manage` |
| admin Copilot 四接口 | HTTP 200，code=1，`llmUsed=True`；brief 7 天 metrics：订单 4 / 有效 1 / GMV ¥95 / 完成率 25% / 客单价 ¥95；菜单：菜品 37/5、套餐 4/2、共 42 项；评价：9 条、均分 3.22、好评 4、差评 3、好评率 44.4%；活动：有效 1、GMV ¥95、券模板 13 张 |
| 无权限校验 | hadeng（STORE_STAFF）访问 `/admin/copilot/brief` → HTTP 403 `{"code":0,"msg":"无权限执行该操作"}`（权限审计表记录） |
| 店长数据范围 | store1admin → `storeScope=STORE, storeId=1` |
| 待审批列表 | 返回 4 条：run#17 REFUND / #8 CREATE_ORDER / #7 CANCEL_ORDER / #4 URGE_ORDER |
| 驳回 | 建测试 run#20 → reject → status=REJECTED，resultSummary="审批驳回：测试驳回-无误操作"，`agent_approval` 记录 REJECT；无步骤执行 |
| 通过 | 建测试 run#21 → approve → status=SUCCEEDED，resultSummary="催单已记录并通知商家（订单 1796814939869）"，steps resolveOrder/recordUrge 均 SUCCEEDED；`agent_approval` 记录 APPROVE |
| 重复审批 | 再次 approve run#21 → code=0，msg="当前任务不在待审批状态" |
| 审计 | `audit_log` 存在 APPROVAL_REJECT/SUCCESS、APPROVAL_APPROVE/BEFORE/SUCCESS 等记录 |
| 前端渲染 | 无头 Edge：`copilot-admin.html` 全量渲染且无「加载失败」；`ops.html` 显示「待审批 4 条」及 4 行；商家端 `/#/copilot` 侧边栏出现「AI 参谋」并渲染 iframe |

截图：`docs/reports/step3-copilot.png`、`docs/reports/step3-ops.png`。

## 5. 已知边界（待你看完后决定下一步）

1. **低毛利清单**：第一版时 `dish` 表没有成本字段，`lowMargin=[]`，页面提示「菜品未维护成本字段」；后续 V55 已新增 `dish.cost_price` 与 Copilot 的 `lowMargin`/毛利率计算（成本未填的菜品仍会汇总并说明），本报告其他内容保持第一版时点口径。
2. **审核队列范围**：列表只返回 `WAITING_APPROVAL` 的 run（按 `id desc limit 100`）；已驳回/已通过记录需要在运行记录/审计里查。审批通过即执行原 run 的 step，暂未做回放页面。
3. **LLM 回退**：没有 key 或调用失败时仍返回模板建议（`llmUsed=false`），不会 500。
4. **测试数据**：验证过程中留在数据库的 run#20（REJECTED）、run#21（SUCCEEDED）及对应审批/步骤记录；如需干净环境可后续清理。
5. **后端生效**：当前 8080 是用户 IDEA 启动的旧代码，**重启一次后端**（会执行 V45 迁移、加载新 Controller）后页面上的 AI 参谋/审批接口才可用；前端静态文件已部署，刷新即可。

## 6. 使用方式
- 重启后端后：
  - 商家端 `http://localhost/`（或 dev `http://localhost:8091/`）左侧菜单 →「AI 参谋」；管理员看全门店，店长看本店。
  - 运营台 `http://localhost/ops.html` → 「AI 写操作待审批」卡片。
- 账号：admin / Zhenxiang@2026!（平台）、store1admin / 123456（金山店长）、store2admin / 123456（台江店长）、store3admin / 123456（仓山店长）。

## 7. 方案 2：对话式 AI 参谋（多轮对话，2026-12-18 追加）

### 7.1 后端
- 新迁移 `V46__copilot_chat_tables.sql`：`copilot_conversation`（employee_id / store_id / days / title / constraints_json）、`copilot_message`（role、content、meta_json）、`copilot_run`（conversation_id、employee_id、store_id、question、data_fields、llm_used、latency_ms、error_msg）。
- `LlmClient.chatMessages(List<Map<String,String>> messages)`：OpenAI 兼容 `/chat/completions`，temperature 0.35，max_tokens 800，失败返回 null。
- `MerchantCopilotService.snapshot(int days)`：只返回确定性 SQL 数据快照（orders / topDishes / dishes / slowDishes / dishCounts / setmealCounts / reviews / badTags / recentBad / campaign / lowMarginNote），不调用 LLM；storeScope 口径与报表一致（平台管理员/店主全部门店，店长本店）。
- `CopilotChatMapper` + `MerchantCopilotChatService` + `MerchantCopilotChatServiceImpl`：
  - 每轮注入：7 条规则的 system prompt + `CONSTRAINTS`（确定性正则抽取的长期约束）+ `FACTS`（数据快照 JSON）+ 最近 8 条历史消息 + 当前问题；模型只做解释/建议，回答经 `AnswerSanitizer`，不写业务表；
  - 约束抽取：不降价/预算¥N/清库存/不做活动/不做满减/不涨价/不做推广/只做堂食，支持“重置约束”“可以降价”“预算不限”等解除；
  - LLM 不可用时回退确定性模板摘要；每轮写 `copilot_run` 可观测；
  - 会话归属校验（employee_id），越权返回“会话不存在或无权访问”。
- `MerchantCopilotChatController`：`POST /admin/copilot/chat`（body: conversationId?/message/days）、`GET /admin/copilot/conversations`、`GET /admin/copilot/conversations/{id}/messages`，类级 `@RequirePermission("copilot:read")`。

### 7.2 前端
- `copilot-admin.html`（线上 html/sky 与 dev-public 两份同步）：新增「AI 参谋对话」卡片，含历史会话列表、消息气泡（含 LLM/模板/耗时元信息）、约束标签、快捷问题（为什么最近订单少？/我不想降价，还有别的办法吗？/预算 500 元怎么做活动？/哪些菜应该下架？）、输入框（Ctrl+Enter 发送）、新建对话；`api()` 支持 POST body。

### 7.3 验证（临时后端 8081，未动用户 8080）
- V46 `success=1`（installed_on 2026-12-18 16:52:48）。
- 三连对话（admin，7 天）：conversation#1，llmUsed=True，latency 1893/2041/2152ms；constraints 依次为 `[]` → `["不降价"]` → `["不降价","预算¥500"]`；回答引用订单 4/有效 1/GMV 95/完成率 25%/评价 3.22 星并遵守约束；`conversations` 1 条，`messages` 6 条。
- 权限与隔离：store2admin 访问 admin 会话消息/发消息 → code=0「会话不存在或无权访问」；store2admin 新建会话 → storeScope=STORE/storeId=2；hadeng（STORE_STAFF）→ HTTP 403 无权限。
- 浏览器（无头 Edge，经临时代理连接 8081）：对话卡片正常渲染历史会话与多轮消息、约束“不降价、预算¥500”、快捷问题与输入框，截图 `docs/reports/step3-chat.png`。
- 测试数据（会话 1/2、4 条 run）已清理。

### 7.4 已知边界
- 推理问写操作（如“帮我下架某菜”）仍只给建议并提示去后台或审批，不自动生成审批单（未接审批出口）；
- 无流式输出，单轮约 1.9–2.2 秒；历史取最近 8 条，暂无会话删除接口；
- 用户 8080/8091 需重启 IDEA 后端加载新 Controller 后生效（V46 已应用）。

