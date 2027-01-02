# 真香外卖 · AI Native 平台

外卖平台（后端 + 用户端 H5 + 商家端 + 平台端 + 骑手端 H5 + AI 点餐管家 / AI 参谋 / AgentOps），一条命令用 Docker 起全栈。

> 当前已完成 4 端 1 后端主链路：用户端、商家端、平台端、骑手端，以及 AI 管家、商家 AI 参谋、骑手履约（V47）、派单与退款流程（V48）、多商户演示数据（V49/V50）、真实转人工与平台人工客服工作台（V51/V52）、人工客服体验优化（V53：WebSocket 实时推送/排队位次/转接/超时提醒/评价/历史查询）、人工客服后续（V54：评价文字/绩效质检统计/按商户门店分配客服）、AI 数据层（V55：提示词品牌统一 + 菜品成本/毛利率/低毛利；V56：知识库按商户/门店隔离、有效期管理与内容扩充）、评测与 Agent 可靠性（LLM Judge 三态+规则兜底、多 Agent 重试/超时/降级）、发票 FAQ 路由修复、Docker/CI/演示脚本。
> AI 能力在 `sky-server` 的 `com.sky.ai` / `com.sky.agent` 包内；商家端源码已从 source map 恢复并重建于 `fly_takeout/merchant-admin-rebuilt`；原 `ops-web`、`sky-ai` 占位已移除，AgentOps 页面位于商家端静态页（如 `html/sky/ops.html`）。

## 核心功能

- **用户端 H5**（`web-user`）：首页、AI 点餐管家、门店/菜单/购物车、下单与模拟支付、配送进度、退款申请、评价、历史订单、AI 客服会话、真实转人工与人工会话。
- **商家端**（`fly_takeout/nginx-1.20.2/html/sky`，源码 `fly_takeout/merchant-admin-rebuilt`）：订单管理（接单/拒单/呼叫骑手/退款审批）、菜单套餐、优惠券、团购核销、评价、门店账号、AI 参谋（经营简报 / 菜单 / 评价 / 活动 / 对话式多轮）与 AI 运营台。
- **平台端**（`platform-admin/`，部署产物 `fly_takeout/nginx-1.20.2/html/platform`）：工作台、门店管理、门店账号、平台订单、平台券、人工客服（客服上线/下线、自动分配工单、实时人工会话、转接、超时提醒、评价与历史查询、分配范围、绩效质检统计）、审计。
- **骑手端 H5**（`rider-app`）：登录/上线、工作台、抢单大厅、任务详情、我的任务、异常上报、收入明细、我的；与用户端同款 UI。
- **AI 链路**：
  - 用户端：`/user/ai/chat` 同步与 `/user/ai/chat/stream` SSE；规则路由 + 追问补槽 + 六大分支（DIRECT / RAG / TOOL / WORKFLOW / CLARIFY / HANDOFF）+ AnswerVerifier + AnswerSanitizer；落库 `ai_message` / `ai_run` / `ai_tool_call`。
  - 商家端：`/admin/copilot/*` 只读 AI 参谋，确定性 SQL facts + LLM 组织建议 + 约束解析，对话式多轮落库 `copilot_conversation` / `copilot_message` / `copilot_run`。
  - 模型：DeepSeek `deepseek-chat`；RAG = Ollama embedding + Qdrant（不可用时回退本地 MySQL 向量）+ BM25 + RRF + rerank + 引用校验。
  - 评测：225 条 `ai_eval_case`（regression 200 / acceptance 24 / online 1），分层评测与 LLM Judge 门控。Judge 采用 PASS/FAIL 严格解析，不可用（空/异常/非 PASS|FAIL）不默认通过，改用意图/工具/关键词/质量规则复核并标记 `needsReview`；多 Agent 专家支持可配重试（默认 2 次）、共享总时限（默认 30s）、超时取消与 `DEGRADED` 降级（`sky-take-out/sky-server/src/main/java/com/sky/service/AiOpsService.java`、`com/sky/agent/service/MultiAgentService.java`）。
- **履约与退款（V48）**：商家接单后任务进入 `WAIT_CALL`，呼叫骑手后变成 `PENDING` 才可抢单；取餐后订单到 `4`，送达后完成；退款申请需填写原因，取餐前 10 分钟自动通过，取餐后商家审核；取消/退款自动取消任务并按配送费 50% 给已接单骑手补偿；三端订单页面自动刷新。
- **人工客服（V51/V52/V53/V54）**：用户说“转人工”或在 AI 边界兜底时创建真实工单并暂停 AI；平台管理端「人工客服」支持客服上线/下线、心跳保活、自动分配给在线且接待最少的客服（每人最多 3 个并发）、等待接入/我的会话/已结束、客服接入、双向消息、结束会话回到 AI；客服离线或心跳超时自动退回队列。V53 进一步支持 WebSocket 实时推送与断线轮询兜底、用户端排队位次/预计等待/客服全忙提示、客服转接、超时提醒与自动关闭、会话评价（满意/不满意）与结束语、完整会话历史筛选查询；V54 新增客服分配范围（全局/按商户/按门店，优先匹配范围内客服，再回退全局客服，接单/转接/待接入列表/排队统计均按范围校验）、客服绩效与质检统计（近 7/30 天：工单数、满意率、平均会话/首响、客服排行、不满意与自动结束质检提醒）以及用户评价补充文字（最多 200 字）。权限码 `handoff:agent`；用户端接口 `/user/ai/handoff/*`，管理端接口 `/admin/handoff/**`（含 `/scopes`、`/stats`），WebSocket `/ws/handoff/user/{userId}` 与 `/ws/handoff/agent/{employeeId}`。
- **工程化**：Dockerfile / Dockerfile.runtime、Docker Compose（app / nginx / redis / qdrant，四容器 healthy；MySQL 复用外部原库）、Actuator 健康检查、GitHub Actions CI 工作流、Nginx 多端路由、Flyway 迁移至 V56（V49/V50 多商户门店数据，V51/V52 人工客服表与坐席权限，V53 人工客服体验字段，V54 客服分配范围与绩效统计索引，V55 菜品成本字段与低毛利分析，V56 知识库商户/门店范围与有效期、内容扩充）、Idempotency-Key 下单幂等。
- **AI 数据层（V55）**：AI 点餐管家人物提示/兜底问候/菜单提示统一为“真香外卖”品牌口径，门店识别改为基于启用门店全名/别名/品牌的动态剥离；菜品新增 `cost_price` 成本字段（后台录入/修改、非负两位小数校验，用户端接口不下发成本），商家 AI 参谋经营简报、菜单建议与对话快照新增 `lowMargin` 低毛利列表、毛利率与“已维护成本 X/Y 道菜”提示，`copilot-admin.html` 展示成本/毛利/毛利率列与低毛利标记。
- **AI 知识库（V56，2026-12-28）**：`ai_knowledge_doc` 增加 `merchant_id/store_id/valid_from/valid_to`，知识块增加 `merchant_id`；检索按“平台全局 → 商户级 → 门店级”三层可见性过滤并在查询时剔除过期知识（`RagRetriever.visibleChunks`）；上传支持商户/门店/有效期并校验门店属于商户，新增知识库选项、改有效期接口；后台 `rag-admin.html` 支持范围与有效期维护及作用域检索。V56 新增菜品做法/食材、金山商户、台江门店、晨光咖啡门店与 2026 冬季活动 5 篇知识（14 块），当前共 13 篇 / 89 块（全局 83 · 商户级 2 · 门店级 4）；`logs/verify_rag_scope.py` 32/32、`logs/verify_rag_ui.py` 通过（详见 `docs/reports/AI数据层第二项知识库隔离与有效期管理记录.md`）。
- **AI 评测与 Agent 可靠性（2026-12-28）**：LLM Judge fail-closed（`judgeStatus=PASS|FAIL|RULE_PASS|RULE_FAIL`，`judgeSource=LLM|RULE_FALLBACK`，`judgeFallback`/`needsReview` 汇总），多 Agent 专家重试/共享超时/超时取消/`DEGRADED` 降级，单测 10 个通过、打包成功；发票问题显式走 `RAG/FAQ` 知识库并移除边界词“转人工处理”，regression 200/200、acceptance 24/24（评测记录见 `docs/reports/AI数据层第四项与发票修复记录.md`）。
- **V56 后复测与 P0 收尾（2026-12-29）**：225 题分层评测复跑通过（regression 200/200、acceptance 24/24、online 1/1，`judgeFallback=0`）；用户端 H5 下单真实请求携带 `Idempotency-Key`（浏览器 CDP 验证订单与幂等记录一致）；并发验收脚本已入库 `scripts/tests/verify_concurrency.py`（10 并发同 Key 仅 1 单、20 并发抢单仅 1 成功），运行说明见 `scripts/tests/README.md`。

## 最快启动（Docker Desktop · 推荐）

前提：Windows 上已安装 Docker Desktop（WSL2 后端），并能正常启动。

1. 打开 **Docker Desktop**，等窗口**左下角显示 `Engine running`**。
2. 首次使用：把 `deploy/.env.example` 复制为 `deploy/.env`，填入 `AI_API_KEY`（DeepSeek 密钥）。**数据库默认连接你原有的 MySQL（`192.168.40.133:3306`，库 `sky_take_out`，账号/密码写在 `deploy/.env` 的 `MYSQL_HOST/MYSQL_PORT/MYSQL_USER/MYSQL_PASSWORD`），不启动 MySQL 容器**；请确保那台虚拟机里的 MySQL 已启动且网络可达。
   如果直接双击启动脚本，脚本发现缺 `.env` 会自动复制模板并提示你填 Key。
3. 双击项目根目录的 **`start-env.bat`**（默认就是 Docker 模式）。
   脚本会执行 `docker compose up -d`，等待后端 healthy（约 10–30 秒），然后自动打开浏览器。
4. 停止服务：双击 **`stop-env.bat`**（保留数据卷；**不影响**原 MySQL 数据库）。
   清空容器数据：`stop-env.bat volumes`（只清 Redis/Qdrant/上传卷；原 MySQL 数据库不受影响）。
5. 使用 Docker 模式后，**不需要**再打开 IDEA、HBuilderX、本机 Nginx、本机 Redis；原 MySQL 所在的虚拟机需要保持开机可访问。

> `start-env.bat` 不会自动重建应用镜像（本机网络不一定能拉取基础镜像）；只有改了后端代码或 Dockerfile 才需要重建，见下文「改了代码怎么更新」。

## Docker Desktop 怎么用（最简版）

Docker Desktop 只是一个**后台引擎**，日常不用在它的界面里点来点去：

1. 每次重启电脑后，打开 Docker Desktop，等左下角 `Engine running` 变绿。
2. 双击 `start-env.bat` 起项目；用完双击 `stop-env.bat`。
3. 想确认有没有在跑：打开 Docker Desktop → 左侧 **Containers**，能看到 `zhenxiang` 分组下的 4 个容器（redis / qdrant / app / nginx），绿点 = 运行中，`app` 显示 `healthy` = 后端健康（数据库连的是外部原 MySQL `192.168.40.133:3306`）。
4. 想看日志：Containers 里点 `zhenxiang-app-1` → Logs；或命令行 `docker compose -f deploy\docker-compose.yml logs -f app`。
5. 左侧 Images 是构建出来的镜像（如 `zhenxiang-app`），Volumes 是数据卷（Redis、Qdrant、上传文件；数据库在外部原 MySQL，不在卷里）；**Gordon / Kubernetes / MCP Toolkit 不需要点**。
6. 想让它开机自启：Docker Desktop → 右上齿轮 Settings → General → 勾选 `Start Docker Desktop when you sign in`。

更完整的 Docker 概念、命令和排查见 [docs/Docker知识点与启动方式.md](docs/Docker知识点与启动方式.md)。

## 三种运行方式

| 模式 | 怎么起 | 适用场景 |
|---|---|---|
| **Docker（默认）** | 双击 `start-env.bat`（或 `start-env.bat docker`） | 演示/验收；依赖 Docker Desktop + 原 MySQL `192.168.40.133:3306` 可达 |
| 本机模式 | `start-env.bat local` | 没有 Docker 时：本机 MySQL 3307 + jar 8080 + 本机 nginx 80 |
| 开发模式 | IDEA 运行 `SkyApplication`（dev profile）+ HBuilderX 运行 `web-user`（H5，端口 8090）/ `rider-app` | 改后端/前端代码 |

`start-env.bat nobrowser` = 不打开浏览器；`start-env.bat local nobrowser` 同理。

> 开发模式：用户端 H5 base 为 `/user/`，HBuilderX 里访问 `http://localhost:8090/user/`；骑手端 H5 base 为 `/rider/`（由 `scripts/build-rider-h5.ps1` 构建并复制到 `html/rider`）。后端默认连 `192.168.40.133:3306`（见 `application-dev.yml`），改本地数据库请自行调整。

## 常用操作

```powershell
# 查看容器状态
docker compose -f deploy\docker-compose.yml ps

# 看后端日志
docker compose -f deploy\docker-compose.yml logs -f app

# 只重启后端（改 .env 后想生效请用 up -d 重建）
docker compose -f deploy\docker-compose.yml restart app

# 停止 / 连数据卷一起删除（慎用）
docker compose -f deploy\docker-compose.yml down
docker compose -f deploy\docker-compose.yml down -v

# 连接原数据库（密码见 deploy\.env 的 MYSQL_PASSWORD）
& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' -h 192.168.40.133 -uroot -p sky_take_out

# 重置演示数据（演示账号、演示顾客地址、农大店菜单、清空 demo 用户的 AI 会话；不动历史订单）
powershell -ExecutionPolicy Bypass -File scripts\demo-reset.ps1

# 重新构建用户端 H5 并同步到 nginx 静态目录（需要本机 HBuilderX 自带的 node + uniapp-cli）
powershell -ExecutionPolicy Bypass -File scripts\build-user-h5.ps1

# 重新构建骑手端 H5 并同步到 nginx 静态目录
powershell -ExecutionPolicy Bypass -File scripts\build-rider-h5.ps1
```

### 改了代码怎么更新

- **商家端 / 平台端页面**（`fly_takeout/nginx-1.20.2/html/` 下）：nginx 直接挂载了宿主机目录，改完刷新浏览器即可（必要时 Ctrl+F5 清缓存）。商家端源码在 `fly_takeout/merchant-admin-rebuilt`，修改后 `npm run build`，将 `dist` 产物同步到 `html/sky`（独立管理页在 `dev-public`，复制到 `html/sky`）。
- **用户端 H5**：改 `web-user` 后运行 `scripts\build-user-h5.ps1`（构建产物会复制到 `fly_takeout/nginx-1.20.2/html/user`），刷新页面。
- **骑手端 H5**：改 `rider-app` 后运行 `scripts\build-rider-h5.ps1`（构建产物会复制到 `fly_takeout/nginx-1.20.2/html/rider`），刷新页面。
- **后端**：在 `sky-take-out` 下本地打包，然后重建 app 镜像并重启（需要能拉取 `eclipse-temurin:17-jre` 基础镜像）：

  ```powershell
  cd sky-take-out
  D:\maven\apache-maven-3.9.4-bin\apache-maven-3.9.4\bin\mvn.cmd -pl sky-server -am -DskipTests package
  copy sky-server\target\sky-server-1.0-SNAPSHOT.jar dist\sky-server.jar
  cd ..
  docker compose -f deploy\docker-compose.yml build app
  docker compose -f deploy\docker-compose.yml up -d app
  ```
- 数据库使用 `deploy/.env` 指定的**外部原 MySQL**（默认 `192.168.40.133:3306`），后端启动时由 Flyway 检查/执行迁移（当前最新迁移 V52）；`deploy/mysql/init/` 是早期容器 MySQL 的初始化脚本，现已不使用、保留作参考。Docker 数据卷只保存 Redis/Qdrant/上传文件（旧的 `zhenxiang_mysql_data` 卷可能还在，可手动删除）。

## 演示与文档

- [8 分钟演示脚本](docs/demo/演示脚本.md)
- [演示失败预案](docs/demo/失败预案.md)
- [录屏清单](docs/demo/录屏清单.md)
- [Docker 知识点与启动方式](docs/Docker知识点与启动方式.md)
- [设计规划与知识书（HTML 单页）](docs/book/book.html)
- [设计规划与知识书（PDF）](docs/book/真香外卖-设计规划与知识书.pdf)
- [后续工作步骤说明书](docs/reports/后续工作步骤说明书.md)
- [项目目标与完成度清单](docs/reports/项目目标与完成度清单.md)
- [AI 管家问答质量诊断与修复方案](docs/reports/AI管家问答质量诊断与修复方案.md)
- [AI 管家链路面试速览（一页 PDF）](docs/reports/AI管家链路面试速览.pdf)
- [Step 3 第一版 · 商家 Copilot 与 AI 写操作审批队列（含对话式参谋）](docs/reports/Step3-商家Copilot与审批队列-第一版.md)
- [骑手端开发完成报告](docs/reports/骑手端开发完成报告.md)
- [派单与退款流程第一版说明](docs/reports/派单与退款流程第一版说明.md)
- [多门店数据与支付问题修复记录](docs/reports/多门店数据与支付问题修复记录.md)
- [人工客服步骤 1–2 完成记录](docs/reports/人工客服步骤1-2完成记录.md)
- [人工客服步骤 3 完成记录](docs/reports/人工客服步骤3完成记录.md)
- [人工客服步骤 4 完成记录](docs/reports/人工客服步骤4完成记录.md)
- [AI 数据层第二项知识库隔离与有效期管理记录](docs/reports/AI数据层第二项知识库隔离与有效期管理记录.md)
- [真香外卖项目微服务升级调研与实施建议报告（DOCX）](docs/reports/真香外卖项目微服务升级调研与实施建议报告.docx) / [PDF](docs/reports/真香外卖项目微服务升级调研与实施建议报告.pdf)
- [多Agent工作流升级 Phase4 完成记录](docs/reports/多Agent工作流升级-Phase4完成记录.md)
- [用户端 UI 概念稿](design/gallery-overview.png)

## 目录结构

```text
ai_delivery_platform/
├─ sky-take-out/            # 后端（Maven 多模块：sky-common / sky-pojo / sky-server；AI 在 sky-server com.sky.ai / com.sky.agent；Flyway 迁移至 V56）
├─ web-user/                # 用户端 uni-app 源码（H5 构建到 nginx 的 html/user；含 AI 管家/人工会话页面）
├─ rider-app/               # 骑手端 uni-app H5 源码（8 页面，同款 UI，构建到 html/rider）
├─ platform-admin/          # 平台管理端静态源码（left-nav + hash 路由；复制到 html/platform）
├─ mp-weixin/               # 用户端小程序源码
├─ fly_takeout/             # 商家端运行目录：nginx-1.20.2/（conf + html/sky 商家端 + html/platform 平台端 + html/user H5 + html/rider H5）
│  └─ merchant-admin-rebuilt/  # 从 source map 恢复并重建的商家端可构建源码工程（webpack5 + TS）
├─ deploy/                  # Docker Compose（app/nginx/redis/qdrant，MySQL 外置）、容器 nginx.conf、.env.example、mysql/init（旧容器 MySQL 初始化脚本，已不使用）
├─ scripts/                 # check-db.ps1、demo-reset.ps1、build-user-h5.ps1、build-rider-h5.ps1
├─ docs/                    # 设计书 book/、诊断与报告 reports/、演示 demo/、SQL sql/、评测 evals/
├─ design/                  # 用户端 UI 概念稿
├─ .local-mysql/            # 本地备用 MySQL 8.0 数据目录（3307，本机模式用）
├─ start-env.bat            # 一键启动（默认 Docker；local 为本机模式）
├─ stop-env.bat             # 一键停止（volumes 参数连数据一起清）
└─ (ops-web/、sky-ai/ 占位已删除；AgentOps 页面在 html/sky/ops.html 等)
```

## 规划约定

- **4 个逻辑端、1 个后端**：用户、商家、骑手、AgentOps；2C2G 只部署一个 Spring Boot。
- **不引入重中间件**：Redis Stream 代替 Kafka，Qdrant 代替 Milvus，自研状态机代替 LangGraph。
- **不搬现有目录**：避免破坏 Maven 相对路径、IDEA 配置和 Nginx 路径。

## 下一步（剩余收尾与后续规划）

1. **人工客服多实例与高级能力**：WebSocket 当前为单实例内存会话表，多实例部署需 Redis Pub/Sub 或 MQ；可继续细化质检评分与客服考核规则。
2. Docker app 镜像用最新代码重建并整体复验（四容器 + 四端全链路，含 V51–V56 迁移）。
3. 录制 8 分钟演示视频（脚本已完成）。
4. 补推 `.github/workflows/ci.yml`（GitHub token 需 workflow 权限）。
5. 安全收口：轮换曾暴露的 DeepSeek Key、开发第三方凭据外置、清理演示弱口令。
6. AI 评测与知识库长期项：acceptance 扩展到 40+、judge 人工抽检固化、持续补充门店/商户知识、重跑最新 regression/acceptance。
7. 质量与工程：补订单幂等/并发/退款状态机/抢单测试，`orders.number` 唯一索引，`idempotency_record` 清理，压测/监控/Outbox。
8. 骑手端 P1/P2（自动派单、转单、健康证/培训、真实地图导航、提现、等级评分等）与商家端原始 template/SCSS 补齐。

按 [后续工作步骤说明书](docs/reports/后续工作步骤说明书.md) 和 [项目目标与完成度清单](docs/reports/项目目标与完成度清单.md) 继续跟踪。
