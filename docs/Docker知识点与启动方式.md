# Docker 知识点与本项目启动方式

> 面向：不熟悉 Docker、只想把项目跑起来并能在面试时讲清的人。
> 读完你会知道：Docker 的几个核心概念、这个项目由哪些容器组成、在 Docker Desktop 里怎么启动/停止/看日志、怎么更新代码、出问题怎么排查。

---

## 一、Docker 是什么（先建立直觉）

- **镜像（Image）**：一个打包好的"应用 + 运行环境"模板，像安装包或菜谱。例如 `redis:7-alpine`、`nginx:1.27-alpine`、本项目构建出来的 `zhenxiang-app`。
- **容器（Container）**：镜像运行起来后的实例，像"按菜谱做出来的一盘菜"。一个镜像可以起多个容器。
- **数据卷（Volume）**：独立于容器的持久化硬盘，容器删了数据还在。本项目 Redis、Qdrant、上传文件在卷里；**MySQL 使用你原来的那台数据库（192.168.40.133:3306），不在容器/卷里**。
- **网络（Network）**：容器之间互相访问的虚拟内网；同网络里用**服务名**当主机名（如 `app:8080`、`redis:6379`）。容器访问外部原 MySQL 走 `192.168.40.133:3306`。
- **Docker Compose**：用一个 YAML 文件描述"一组容器怎么一起跑"（`docker-compose.yml`），一条命令全部启动/停止。
- **Docker Desktop**：Windows 上的 Docker 图形外壳，自带引擎（Engine）和界面；**引擎在运行**就够用，界面里的容器操作是可选的。

一句话对比：虚拟机是"虚拟一台电脑"，Docker 容器是"共享内核、只隔离进程与文件系统的轻量运行环境"，所以启动快、占用小。

---

## 二、本项目的 Docker 结构

```
浏览器（宿主机）
   │  http://localhost/…
   ▼
nginx 容器（唯一对外发布 80 端口）
   ├─ /            → 商家端静态页 html/sky
   ├─ /platform/   → 平台端静态页 html/platform
   ├─ /user/       → 用户端 H5（uni-app 构建产物）
   ├─ /api/        → app:8080/admin/（管理接口）
   ├─ /api/user/   → app:8080/user/（用户端接口 + AI SSE 流）
   ├─ /api/actuator/health → app:8080/actuator/health
   ├─ /upload/     → app:8080/upload/（图片）
   └─ /ws/         → app:8080/ws/（WebSocket）
                       │
app 容器（Spring Boot 3 + Java 17，2C2G 友好，-Xmx512m）
   ├─ 原 MySQL 192.168.40.133:3306（外部，不在容器里；数据保持原样）
   ├─ redis 容器   :6379  ── 数据卷 redis_data
   └─ qdrant 容器  :6334  ── 数据卷 qdrant_data（向量检索，可选；默认 AI_EMBEDDING_ENABLED=false 时走 BM25）
```

关键点（**面试可直接讲**）：

1. **只暴露一个端口**：只有 nginx 的 80 映射到宿主机；Redis/Qdrant/后端在 Compose 内网里用服务名互访，**MySQL 直连你原来的 `192.168.40.133:3306`**（环境变量 `MYSQL_HOST/MYSQL_PORT/MYSQL_USER/MYSQL_PASSWORD` 来自 `deploy/.env`）。
2. **数据库不变**：Docker 不再启动 MySQL 容器，`deploy/.env` 默认就是原库 `192.168.40.133:3306 / sky_take_out / root`（密码在 `.env`，不在文档）。Flyway 在后端启动时对原库做版本检查/迁移；`deploy/mysql/init/*.sql` 是早期容器 MySQL 的脚本，现已不使用、仅保留作参考。启动脚本 `start-env.bat` 会先检查原库端口可达，连不上会直接报错暂停。
3. **健康检查与启动顺序**：`redis` 有健康检查；`app` 的镜像内置 `HEALTHCHECK`（`curl /actuator/health`，start-period 40s）；`nginx` 通过 `depends_on: app: service_healthy` 等后端健康后才启动（app 健康检查会依赖它能连上原 MySQL）。
4. **镜像构建策略**：本地/Compose 用 `sky-take-out/Dockerfile.runtime`，直接复制本机 `mvn package` 产出的 `dist/sky-server.jar`，避免每次在容器里重新下载 Maven 依赖；`Dockerfile` 多阶段构建留给 CI 或无本机 Maven 的环境。
5. **配置外置**：`deploy/.env` 提供数据库密码、AI Key、JWT 密钥、端口等，`application-prod.yml` 全部通过环境变量读取（`${MYSQL_HOST:mysql}` 等），容器重建即可换配置。
6. **数据落地**：`redis_data`、`qdrant_data`、`upload_data` 三个具名卷；`down` 不会删，`down -v` 才会删（原 MySQL 不受影响；旧的 `zhenxiang_mysql_data` 卷可能残留在本机，可手动删除）。

---

## 三、启动方式（三种，任选其一）

### 方式 A：Docker Desktop 模式（推荐，日常演示就用它）

**准备（只做一次）**

1. 确认已安装并打开 Docker Desktop，窗口左下角显示绿点 + `Engine running`；并确认原数据库所在的虚拟机/机器 `192.168.40.133:3306` 已开机、MySQL 在跑。
2. 检查 `deploy/.env` 是否存在且填了 `AI_API_KEY`（DeepSeek 密钥）；没有的话先复制 `deploy/.env.example` 为 `deploy/.env` 再改。其他值默认即可。

**每次使用**

1. 打开 Docker Desktop（开机后等 `Engine running`）。
2. 双击项目根目录 **`start-env.bat`**。
   - 脚本做的事：检查引擎是否在跑 → 检查 `.env` → `docker compose up -d` → 轮询等 `zhenxiang-app-1` 变成 `healthy`（最多约 60 秒）→ 打印地址并打开浏览器。
3. 用浏览器访问：

| 入口 | 地址 | 账号 |
|---|---|---|
| 用户端 H5 | <http://localhost/user/> | `demo` / `123456` |
| 用户端 H5（PC 手机壳页） | <http://localhost/user/static/pc.html> | 同上 |
| AI 点餐页 | <http://localhost/user/#/pages/ai/index> | 同上 |
| 商家端 | <http://localhost/> | `admin` / `Zhenxiang@2026!` |
| AI 运营台 | <http://localhost/ops.html> | 同上 |
| 知识库管理 | <http://localhost/rag-admin.html> | 同上 |
| 平台端 | <http://localhost/platform/> | 同上 |
| 健康检查 | <http://localhost/api/actuator/health> | 返回 `{"status":"UP"}` |

> 访问注意：`http://localhost/` 是商家端；`/user/` 才是用户端 H5。如果直接开 `http://localhost/static/pc.html`（少了 `/user/`）会命中商家端 SPA 的回退页而白屏，这不是 Docker 没启动。Docker 模式下 IDEA、HBuilderX、本机 Nginx、本机 MySQL/Redis 都可以关闭。

4. 演示结束：双击 **`stop-env.bat`**（保留数据卷；不影响原 MySQL）。
5. 想清掉容器数据重来：`stop-env.bat volumes`（只清 Redis/Qdrant/上传卷，**原 MySQL 不受影响**）。

**在 Docker Desktop 界面里能看到什么**

- **Containers 页**：`zhenxiang` 分组下有 4 个容器：
  - `zhenxiang-redis-1`、`zhenxiang-qdrant-1`、`zhenxiang-app-1`（带 healthy 标记）、`zhenxiang-nginx-1`。数据库不在这里。
  - 绿点 = 运行中；红/灰 = 停止或异常；行尾的 ▶ 是启动，■ 是停止，垃圾桶是删除（**不要随便删数据卷**）。
  - 点开一个容器能看到 **Logs（日志）**、**Files（文件）**、**Stats（CPU/内存）**、**Exec（进容器终端）**。
- **Images 页**：`zhenxiang-app`（项目后端镜像）、`redis:7-alpine`、`qdrant/qdrant:v1.12.4`、`nginx:1.27-alpine`（`mysql:8.0` 可能残留，可删）。
- **Volumes 页**：`zhenxiang_redis_data`、`zhenxiang_qdrant_data`、`zhenxiang_upload_data`（名字前缀是 compose 项目名 `zhenxiang`）。
- **Settings（右上齿轮）→ General**：可勾选 `Start Docker Desktop when you sign in`，开机自动启动引擎。
- **不需要点**：Gordon、Kubernetes、MCP Toolkit、Docker Hub 里乱七八糟的镜像、Extensions。

**常见疑问**

- *要不要每次在界面里点启动？* 不用。只要引擎在跑，双击 `start-env.bat` 就全起了。界面里看到的只是结果。
- *电脑重启后要干嘛？* 先打开 Docker Desktop 等绿灯，再双击 `start-env.bat`。
- *为什么不用打开 IDEA / HBuilderX / 本机 Nginx？* 后端 jar 在 app 容器里跑，H5 已构建到 nginx 的 `/usr/share/nginx/html/user`，Nginx 在容器里——本机这些都不用开。**但数据库不是容器了：`192.168.40.133` 那台原 MySQL 必须开着且网络可达**（Windows 直接跑的话就是那台虚拟机/服务器）。
- *能同时开本机 MySQL/IDEA 后端吗？* Compose 没有把 3306/8080/6379 映射到宿主机，所以不与本机服务冲突；但 **80 端口只能有一个 Nginx**，用 Docker 模式前先关掉本机 nginx（`fly_takeout\nginx-1.20.2\nginx.exe -s quit` 或 `stop-env.bat local`）。

**启动脚本参数**

- `start-env.bat` → Docker 模式并打开浏览器
- `start-env.bat nobrowser` → Docker 模式，不打开浏览器
- `start-env.bat local` → 本机模式（本机 MySQL 3307 + 本机 jar 8080 + 本机 nginx 80），没有 Docker 时用
- `stop-env.bat` / `stop-env.bat volumes`

### 方式 B：本机模式（不依赖 Docker）

```powershell
start-env.bat local
stop-env.bat
```

使用 `.local-mysql`（3307）、`D:\jdk17\bin\java.exe` 启动 jar（8080）、`fly_takeout\nginx-1.20.2\nginx.exe`（80，配置为 `fly_takeout\nginx-1.20.2\conf\nginx.conf`）。适合没开 Docker Desktop 时应急。

### 方式 C：开发模式（改代码时）

- 后端：IDEA 打开 `sky-take-out`，运行 `SkyApplication`（`--spring.profiles.active=dev`，默认连 `application-dev.yml` 里的 MySQL，可改成本地）。
- 前端 H5：HBuilderX 运行 `web-user` 到浏览器（端口 8090）；因为 H5 路由 base 已改 `/user/`，访问 <http://localhost:8090/user/>。
- 不要和 Docker 模式同时折腾同一份数据（改代码建议单独用 dev 库/dev 数据）。

---

## 四、常用命令速查（在项目根目录执行）

| 目的 | 命令 |
|---|---|
| 启动全栈 | `docker compose -f deploy\docker-compose.yml up -d`（启动前可跑 `scripts\check-db.ps1` 检查原 MySQL） |
| 查看状态/健康 | `docker compose -f deploy\docker-compose.yml ps` |
| 看后端日志 | `docker compose -f deploy\docker-compose.yml logs -f app` |
| 看全部日志 | `docker compose -f deploy\docker-compose.yml logs --tail 100` |
| 重启后端 | `docker compose -f deploy\docker-compose.yml restart app` |
| 改了 `.env` 让配置生效 | `docker compose -f deploy\docker-compose.yml up -d` |
| 改了 nginx 配置 | `docker compose -f deploy\docker-compose.yml up -d nginx` |
| 停止（保留数据） | `docker compose -f deploy\docker-compose.yml down` |
| 停止并清空数据卷 | `docker compose -f deploy\docker-compose.yml down -v` |
| 进入 app 容器 | `docker exec -it zhenxiang-app-1 sh` |
| 连接原 MySQL | `& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' -h 192.168.40.133 -uroot -p sky_take_out`（密码在 `deploy/.env`） |
| 看后端健康 | `curl http://localhost/api/actuator/health` |
| 查看容器资源 | `docker stats` |
| 查看镜像 | `docker images` |
| 查看数据卷 | `docker volume ls` |

**重建 app 镜像（改了后端代码之后）**

```powershell
cd sky-take-out
D:\maven\apache-maven-3.9.4-bin\apache-maven-3.9.4\bin\mvn.cmd -pl sky-server -am -DskipTests package
copy sky-server\target\sky-server-1.0-SNAPSHOT.jar dist\sky-server.jar
cd ..
docker compose -f deploy\docker-compose.yml build app
docker compose -f deploy\docker-compose.yml up -d app
```

**前端**

- 商家端/平台端：直接改 `fly_takeout/nginx-1.20.2/html/{sky,platform}` 下文件，刷新浏览器（必要时 Ctrl+F5）。
- 用户端 H5：改 `web-user` 后执行 `powershell -ExecutionPolicy Bypass -File scripts\build-user-h5.ps1`（需要本机 HBuilderX 自带的 node 与 uniapp-cli），产物自动复制到 `fly_takeout/nginx-1.20.2/html/user`。

**演示数据重置**

```powershell
powershell -ExecutionPolicy Bypass -File scripts\demo-reset.ps1
```

会重置：demo 账号（id=5，密码 123456）、默认地址（演示顾客）、农大店菜单（8 道菜）、demo 用户 AI 会话与购物车；**不删除历史订单**。

---

## 五、常见问题排查

| 现象 | 原因与解决 |
|---|---|
| `Cannot connect to the Docker daemon` / `docker info` 失败 | Docker Desktop 没开或还在启动；打开它等 `Engine running` |
| 启动脚本提示 `[ERROR] app 容器不健康` | 先跑 `powershell -ExecutionPolicy Bypass -File scripts\check-db.ps1` 查原 MySQL 连通性；再 `docker compose -f deploy\docker-compose.yml logs app --tail 100`；常见：原 MySQL 所在虚拟机没开/网络不通、`.env` 的 `MYSQL_HOST/PORT/USER/PASSWORD` 不对或 Flyway 迁移出错 |
| nginx 容器起不来 / 80 端口占用 | 本机 nginx 或别的进程占了 80：`netstat -ano | findstr ":80 "`，停掉它（`stop-env.bat local` 或任务管理器），或改 `deploy/.env` 的 `HTTP_PORT=8088` 再 `up -d`，访问 `http://localhost:8088/` |
| AI 回复一直是模板/资料不足，后端日志有 `401` | `deploy/.env` 的 `AI_API_KEY` 是占位值或无效；改成自己的 Key 后 `docker compose -f deploy\docker-compose.yml up -d` 重建 app |
| 商家端/平台端白屏或旧页面 | Ctrl+F5 强刷；确认 URL 末尾斜杠（`/user/`、`/platform/`）；查看 nginx 日志 |
| 登录 401/无权限 | 用上方演示账号；管理员登录 token 头名是 `token`（用户端是 `authentication`）；改过 JWT 密钥需重新登录 |
| 数据库读写 | 连原 MySQL：`& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' -h 192.168.40.133 -uroot -p sky_take_out`（密码见 `deploy/.env`）。容器数据卷不含数据库；重置演示数据用 `scripts\demo-reset.ps1` |
| `docker build` 拉基础镜像 401/超时 | 本机镜像源不稳定；有现成 `zhenxiang-app` 镜像时不要 `--build`；重建 app 时可切换 Docker Desktop 的镜像源，或换网络 |
| 磁盘占用变大 | `docker system df` 查看；确认无用的镜像再 `docker image prune`（**不要** `docker system prune -a --volumes`，会删数据卷） |
| 原数据库连不上 | 先确认 `192.168.40.133` 可 ping 通、MySQL 已启动；运行 `powershell -ExecutionPolicy Bypass -File scripts\check-db.ps1`；Docker 网络与宿主机网络不同，确认防火墙放行 3306；`start-env.bat` 会在启动前自动检查并提示 |

---

## 六、在面试时怎么讲这套 Docker 化（30 秒版）

> "项目是 4 个容器的 Compose：redis、qdrant、app、nginx；MySQL 直接沿用原来的外部数据库（`192.168.40.133:3306`，只改 `deploy/.env` 的 `MYSQL_*` 接入），不复制数据。宿主机只暴露 nginx 80，后端 8080 和 Redis/Qdrant 都在内部网络按服务名互访。app 镜像用本机 Maven 产物打运行镜像（避免容器里重复拉依赖），镜像里带 Actuator 健康检查，nginx 用 `depends_on: service_healthy` 等后端就绪。启动脚本先检查原库端口、再 compose up、等 healthy。配置全部走 `.env`，AI Key、数据库密码、JWT 密钥都不进仓库。容器数据用 Redis/Qdrant/上传三个具名卷持久化，`down` 不丢、`down -v` 才清且不影响原 MySQL。前端静态页是目录挂载，H5 有构建脚本。日常就是开 Docker Desktop、确保原 MySQL 可访问、双击 `start-env.bat`，不依赖 IDEA/HBuilderX/本机 nginx。"

---

## 七、相关文件

- `deploy/docker-compose.yml` · `deploy/nginx.conf` · `deploy/.env.example` · `deploy/mysql/init/*.sql`（旧脚本，未使用）
- `sky-take-out/Dockerfile.runtime`（运行镜像）· `sky-take-out/Dockerfile`（多阶段构建，CI 用）
- `start-env.bat` · `stop-env.bat` · `scripts/check-db.ps1` · `scripts/demo-reset.ps1` · `scripts/build-user-h5.ps1`
- `deploy/README.md`（部署细节与变量表）
