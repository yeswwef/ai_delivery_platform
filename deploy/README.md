# deploy · Docker Compose 一键部署（容器：redis / qdrant / app / nginx；数据库使用原 MySQL）

> 状态：**已启用**（Step 1 完成）。根目录 `start-env.bat` 默认就是这里的 Compose 栈；本地无 Docker 时可用 `start-env.bat local` 走本机模式。

## 启动 / 停止

在项目根目录执行（推荐直接双击 `start-env.bat` / `stop-env.bat`）：

```powershell
# 启动全部服务（首次会先写 deploy/.env 模板，填好后再运行）
docker compose -f deploy\docker-compose.yml up -d

# 查看状态与健康
docker compose -f deploy\docker-compose.yml ps
curl http://localhost/api/actuator/health   # 应返回 {"status":"UP"}

# 看日志
docker compose -f deploy\docker-compose.yml logs -f app

# 停止（保留数据卷）
docker compose -f deploy\docker-compose.yml down

# 停止并删除数据卷（清空 Redis/Qdrant/上传文件，不影响原 MySQL 数据库）
docker compose -f deploy\docker-compose.yml down -v
```

也可以直接打开 Docker Desktop → Containers → `zhenxiang` 分组查看 4 个容器（app 为 `healthy` 即后端就绪）。数据库不在这里：请求会连到 `deploy/.env` 指定的原 MySQL（默认 `192.168.40.133:3306`）。

## 服务与端口

| 服务 | 镜像/构建 | 对外端口 | 数据卷 | 健康检查 | 依赖 |
|---|---|---|---|---|---|
| `redis` | `redis:7-alpine` | 不暴露宿主机（6379） | `redis_data` | `redis-cli ping` | — |
| `qdrant` | `qdrant/qdrant:v1.12.4` | 不暴露宿主机（6334 gRPC） | `qdrant_data` | — | — |
| `app` | 由 `../sky-take-out/Dockerfile.runtime` 构建，复用 `dist/sky-server.jar` | 内部 8080，经 nginx 代理访问 | `upload_data`（`/app/upload`） | 容器内 `curl /actuator/health`（start-period 40s） | redis healthy；外部原 MySQL `MYSQL_HOST:MYSQL_PORT` 可达 |
| `nginx` | `nginx:1.27-alpine` | `${HTTP_PORT:-80}:80` | `./nginx.conf` 只读 + `../fly_takeout/nginx-1.20.2/html` 只读 | 依赖 app healthy | app |

容器之间用 Compose 默认网络按服务名通信（`app:8080`、`redis:6379`、`qdrant:6334`）。**数据库不在容器里**：`app` 直接连接 `deploy/.env` 里的 `MYSQL_HOST:MYSQL_PORT`（默认 `192.168.40.133:3306`，即 `application-dev.yml` 原来那台 MySQL）。**只有 nginx 的 80 端口对宿主机开放**。

## 文件清单

| 文件 | 用途 |
|---|---|
| `docker-compose.yml` | 4 服务编排：redis、qdrant、app、nginx（MySQL 用外部原库） |
| `nginx.conf` | 容器内 Nginx 配置：商家端 `/`、平台 `/platform/`、用户端 H5 `/user/`、`/api/`→admin、`/api/user/`→user（SSE 不缓冲）、`/upload/`、`/ws/`、`/api/actuator/health` |
| `.env.example` | 环境变量模板（复制为 `.env`；`.env` 在 `.gitignore` 中，切勿提交） |
| `.env` | 本机实际配置（已存在，含数据库 HOST/PORT/账号/口令与 AI Key；不随仓库分发） |
| `mysql/init/*.sql` | 早期容器 MySQL 的初始化脚本（建表/种子/授权），**现已不使用**，仅保留作参考 |

数据库使用外部原 MySQL（默认 `192.168.40.133:3306`、库 `sky_take_out`）；后端启动时 Flyway 会检查/迁移到最新版本（当前 V44）。`deploy/.env` 改 `MYSQL_*` 后执行 `up -d` 重建 app。初始化脚本不再执行，演示数据重置用 `scripts\demo-reset.ps1`（它也会读 `.env` 连原库）。

## 环境变量（deploy/.env）

| 变量 | 默认/说明 |
|---|---|
| `MYSQL_HOST` / `MYSQL_PORT` | 原 MySQL 地址，默认 `192.168.40.133` / `3306` |
| `MYSQL_DATABASE` | `sky_take_out` |
| `MYSQL_USER` / `MYSQL_PASSWORD` | 原 MySQL 账号/密码（当前为 `root/1234`，仅本机使用，请勿提交） |
| `SPRING_PROFILES_ACTIVE` | `prod`（读取 `application-prod.yml`，全部走环境变量） |
| `JAVA_OPTS` | `-Xms256m -Xmx512m -XX:+UseG1GC` |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_MODEL` | DeepSeek 网关地址、Key（**必须填自己的 Key**，占位值会导致 AI 回退/401）、模型 `deepseek-chat` |
| `AI_EMBEDDING_ENABLED` | 默认 `false`：向量检索走 BM25；`true` 时需要能访问 `OLLAMA_BASE_URL` 的 embedding 服务 |
| `OLLAMA_BASE_URL` / `AI_EMBEDDING_MODEL` | `http://host.docker.internal:11434` / `mxbai-embed-large` |
| `QDRANT_HOST` / `QDRANT_GRPC_PORT` | `qdrant` / `6334` |
| `JWT_ADMIN_SECRET` / `JWT_USER_SECRET` | 改 `.env`；改完需 `up -d` 重建 app，旧 token 全部失效 |
| `HTTP_PORT` | 默认 `80`，改端口后访问 `http://localhost:<端口>/` |

> 改了 `.env` 后执行 `docker compose -f deploy\docker-compose.yml up -d`（compose 会自动重建环境变量有变化的 app 容器）。改 `deploy/nginx.conf` 后执行 `docker compose -f deploy\docker-compose.yml up -d nginx`。

## 重新构建 app 镜像

Compose 的 `app` 使用 `Dockerfile.runtime`（不提供 `build.args` 等复杂逻辑），把本机打好的 jar 复制进镜像，避免容器内重复下载 Maven 依赖：

```powershell
cd sky-take-out
D:\maven\apache-maven-3.9.4-bin\apache-maven-3.9.4\bin\mvn.cmd -pl sky-server -am -DskipTests package
copy sky-server\target\sky-server-1.0-SNAPSHOT.jar dist\sky-server.jar
cd ..
docker compose -f deploy\docker-compose.yml build app
docker compose -f deploy\docker-compose.yml up -d app
```

说明：
- 构建需要本机能拉取 `eclipse-temurin:17-jre` 基础镜像（首次）。本机当前网络下 `docker.m.daocloud.io` 镜像源可能返回 401，若拉不到需换镜像源或使用已有镜像（**仅改业务 jar 时也可以 `docker cp` 进容器应急**，正式仍建议重建镜像）。
- `Dockerfile`（多阶段，在容器内 Maven 构建）保留给 CI/无本机 Maven 的环境使用；本地与 Compose 用 `Dockerfile.runtime`。
- 只改前端静态页无需重建镜像：`../fly_takeout/nginx-1.20.2/html` 是目录挂载，改完刷新即可；用户端 H5 用 `scripts\build-user-h5.ps1` 重新构建到 `html/user`。

## 与「本机模式」的关系

- 本机模式（`start-env.bat local`）：本机 MySQL 3307 + 本机 jar 8080 + 本机 `fly_takeout\nginx-1.20.2\nginx.exe`（80 端口，使用 `fly_takeout/nginx-1.20.2/conf/nginx.conf`）。
- Docker 模式（默认）：Compose 的 redis/qdrant/app/nginx 在容器里，使用本目录的 `nginx.conf`；数据库连外部原 MySQL（`192.168.40.133:3306`）。
- 两套 Nginx 配置路径不同，不要混用；两套模式也不要同时占用 80 端口（先 `stop-env.bat local` 再切 Docker，反之亦然）。

## 排查

| 现象 | 处理 |
|---|---|
| `Cannot connect to the Docker daemon` | 打开 Docker Desktop，等左下角 `Engine running` |
| 80 端口被占用 / nginx 容器起不来 | `netstat -ano | findstr ":80 "` 找到本机 nginx/其他进程并停掉，或改 `.env` 的 `HTTP_PORT` |
| `app` 一直 unhealthy | 先运行 `powershell -ExecutionPolicy Bypass -File scripts\check-db.ps1` 看原 MySQL 是否可达；再 `docker compose -f deploy\docker-compose.yml logs app --tail 100`；常见原因：原 MySQL 虚拟机没开/网络不通、`.env` 的 `MYSQL_HOST/PORT/USER/PASSWORD` 不对。`start-env.bat` 启动前会自动检查数据库连通性并暂停报错 |
| AI 回答总落到模板/资料不足、日志有 401 | 检查 `deploy/.env` 的 `AI_API_KEY` 是否占位值，改完执行 `up -d` 重建 app；日志搜 `HTTP 401` |
| 页面白屏/旧内容 | Ctrl+F5 强制刷新；核对 `/user/`、`/platform/` 的末尾斜杠；查看 nginx 容器日志 |
| 想清空容器数据 | `stop-env.bat volumes` 后重新 `start-env.bat`（只清 Redis/Qdrant/上传卷；原 MySQL 数据不动） |

## 安全与 2C2G 提示

- 不要把真实密码/Key 写进仓库或文档；`.env` 不入库。
- 生产环境要补 HTTPS、备份、日志轮转、限流、改默认口令。
- 2C2G 预算：OS 300MB + Nginx 30MB + Redis 100MB + Qdrant 120MB + JVM 700MB ≈ 1.25GB（MySQL 在外部原数据库机器上），加 2G swap；不要在同一台机器上再跑本机 LLM/embedding/rerank。
- 上传目录用 `upload_data` 卷持久化；Redis/Qdrant 数据在各自卷中；MySQL 数据在 `192.168.40.133` 原库里。
