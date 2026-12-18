# 真香外卖 · AI Native 平台

外卖平台（后端 + 用户端 H5 + 商家端 + 平台端 + AI 点餐管家），一条命令用 Docker 起全栈。

> 骑手端 `rider-app`、`ops-web`、`sky-ai` 目前仍是规划占位（见下方目录结构）。AI 能力实际在 `sky-server` 的 `com.sky.ai` / `com.sky.agent` 包内。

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

### 访问地址与演示账号

| 入口 | 地址 | 账号 |
|---|---|---|
| 用户端 H5 | <http://localhost/user/> | `demo` / `123456` |
| 用户端 H5（PC 手机壳页） | <http://localhost/user/static/pc.html> | 同上 |
| AI 点餐页 | <http://localhost/user/#/pages/ai/index> | 同上 |
| 商家端后台 | <http://localhost/> | `admin` / `Zhenxiang@2026!` |
| AI 运营台 | <http://localhost/ops.html> | 同上 |
| AI 知识库 | <http://localhost/rag-admin.html> | 同上 |
| 其他管理页 | `refund-admin.html` / `review-admin.html` / `coupon-admin.html` / `store-accounts.html` | 同上 |
| 平台管理端 | <http://localhost/platform/> | `admin` / `Zhenxiang@2026!` |
| 健康检查 | <http://localhost/api/actuator/health> | 应返回 `{"status":"UP"}` |

> 这些是本地演示用初始口令；部署到公网前请改密并更换 `deploy/.env` 中的密钥。
>
> 注意：`http://localhost/` 是商家端后台；如果打开 `http://localhost/static/pc.html` 会落到商家端 SPA 并显示白屏——用户端手机壳页是 `/user/static/pc.html`，不要漏掉 `/user/` 前缀。
> Docker 模式下不需要打开 IDEA、HBuilderX、本机 Nginx 或本机 MySQL；只要 Docker Desktop 在运行且原 MySQL `192.168.40.133:3306` 可达，双击 `start-env.bat` 即可（脚本会先检查数据库）。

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
| 开发模式 | IDEA 运行 `SkyApplication`（dev profile）+ HBuilderX 运行 `web-user`（H5，端口 8090） | 改后端/前端代码 |

`start-env.bat nobrowser` = 不打开浏览器；`start-env.bat local nobrowser` 同理。

> 开发模式：H5 路由 base 已改为 `/user/`，HBuilderX 里访问 `http://localhost:8090/user/`；后端默认连 `192.168.40.133:3306`（见 `application-dev.yml`），改本地数据库请自行调整。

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
```

### 改了代码怎么更新

- **商家端 / 平台端页面**（`fly_takeout/nginx-1.20.2/html/` 下）：nginx 直接挂载了宿主机目录，改完刷新浏览器即可（必要时 Ctrl+F5 清缓存）。
- **用户端 H5**：改 `web-user` 后运行 `scripts\build-user-h5.ps1`（构建产物会复制到 `fly_takeout/nginx-1.20.2/html/user`），刷新页面。
- **后端**：在 `sky-take-out` 下本地打包，然后重建 app 镜像并重启（需要能拉取 `eclipse-temurin:17-jre` 基础镜像）：

  ```powershell
  cd sky-take-out
  D:\maven\apache-maven-3.9.4-bin\apache-maven-3.9.4\bin\mvn.cmd -pl sky-server -am -DskipTests package
  copy sky-server\target\sky-server-1.0-SNAPSHOT.jar dist\sky-server.jar
  cd ..
  docker compose -f deploy\docker-compose.yml build app
  docker compose -f deploy\docker-compose.yml up -d app
  ```
- 数据库使用 `deploy/.env` 指定的**外部原 MySQL**（默认 `192.168.40.133:3306`），后端启动时由 Flyway 检查/执行迁移；`deploy/mysql/init/` 是早期容器 MySQL 的初始化脚本，现已不使用、保留作参考。Docker 数据卷只保存 Redis/Qdrant/上传文件（旧的 `zhenxiang_mysql_data` 卷可能还在，可手动删除）。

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
- [用户端 UI 概念稿](design/gallery-overview.png)

## 目录结构

```text
ai_delivery_platform/
├─ sky-take-out/            # 后端（Maven 多模块：sky-common / sky-pojo / sky-server；sky-ai 为规划占位）
├─ web-user/                # 用户端 uni-app 源码（H5 由它构建到 nginx 的 html/user）
├─ mp-weixin/               # 用户端小程序源码
├─ fly_takeout/             # 商家端运行目录：nginx-1.20.2/（conf + html/sky 商家端 + html/platform 平台端 + html/user H5）
├─ deploy/                  # Docker Compose、容器 nginx.conf、.env.example、mysql/init（旧容器 MySQL 初始化脚本，已不使用）
├─ scripts/                 # check-db.ps1、demo-reset.ps1、build-user-h5.ps1
├─ docs/                    # 设计书 book/、诊断与报告 reports/、演示 demo/、SQL sql/
├─ design/                  # 用户端 UI 概念稿
├─ .local-mysql/            # 本地备用 MySQL 8.0 数据目录（3307，本机模式用）
├─ start-env.bat            # 一键启动（默认 Docker；local 为本机模式）
├─ stop-env.bat             # 一键停止（volumes 参数连数据一起清）
├─ rider-app/               # 规划占位：骑手端
└─ ops-web/                 # 已清理（AgentOps 前端在商家端静态页）
```

## 规划约定

- **4 个逻辑端、1 个后端**：用户、商家、骑手、AgentOps；2C2G 只部署一个 Spring Boot。
- **不引入重中间件**：Redis Stream 代替 Kafka，Qdrant 代替 Milvus，自研状态机代替 LangGraph。
- **不搬现有目录**：避免破坏 Maven 相对路径、IDEA 配置和 Nginx 路径。

## 下一步

- 按 [后续工作步骤说明书](docs/reports/后续工作步骤说明书.md) 继续：Step 3 商家 Copilot 与审批队列、Step 4 骑手履约、Step 5 评测与知识库长期项。
