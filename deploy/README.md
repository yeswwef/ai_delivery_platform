# deploy（部署骨架）

> 状态：骨架，**尚未启用**。当前本地仍使用 `fly_takeout` 里的 nginx 和根目录 `start-env.bat`。

## 目标拓扑

```text
Internet
  │
Nginx :80/:443
  ├─ /          → 商家端静态资源
  ├─ /h5/       → 用户端 H5
  ├─ /rider/    → 骑手端 H5
  ├─ /ops/      → AgentOps
  ├─ /api/      → sky-server:8080
  └─ /ws/       → sky-server:8080（WebSocket）
        │
   sky-server（1 个 JVM）
        ├─ MySQL 8.0
        ├─ Redis 7
        └─ Qdrant
```

## 2C2G 预算

| 组件 | 预算 |
|---|---|
| OS + 基础进程 | 300 MB |
| Nginx | 30 MB |
| MySQL | 400 MB |
| Redis | 100 MB |
| Qdrant | 120 MB |
| Spring Boot | 700 MB |
| 余量 | ~350 MB |

建议加 2G swap，JVM `-Xms256m -Xmx512m`，不要在本机跑 LLM/embedding/rerank。

## 文件

- `docker-compose.yml`：MySQL/Redis/Qdrant 基础设施（`infra` profile）；app/nginx 待 Dockerfile 就绪后补。
- `nginx.conf`：目标反向代理配置模板，路径按实际静态目录调整。
- `.env.example`：环境变量样例，复制为 `.env` 后改密码。

## 使用方式（未来）

```bash
cd deploy
cp .env.example .env
# 修改 .env 中的密码
docker compose --profile infra up -d
```

app/nginx 服务接入前，不要直接把这份 compose 当生产配置。

## 注意

- 不要把真实密码提交到 Git。
- 生产必须配 HTTPS、备份、日志轮转、防火墙。
- 2C2G 上不要同时跑 MySQL 容器和宿主机 MySQL；二选一。
- 现有 `fly_takeout/nginx-1.20.2/conf/nginx.conf` 是当前可用配置，本目录是目标配置，不要混用。
