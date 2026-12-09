# Qdrant 向量库运维手册

本目录记录 `sky_take_out` 的 Qdrant 持久化向量库，替代原来的进程内 `SimpleVectorStore`。

## 1. 部署信息

| 项 | 值 |
|---|---|
| 版本 | Qdrant 1.20.2（Windows x86_64） |
| 安装目录 | `D:\qdrant` |
| 可执行文件 | `D:\qdrant\qdrant.exe` |
| 配置文件 | `D:\qdrant\config\config.yaml` |
| 数据目录 | `D:\qdrant\storage` |
| HTTP | `127.0.0.1:6333` |
| gRPC | `127.0.0.1:6334` |
| collection | `sky_knowledge` |
| 向量维度 | 1024（Ollama `mxbai-embed-large`） |
| 距离 | Cosine |

只监听本机，公网不要直接暴露 6333/6334。

## 2. 启动与健康检查

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File D:\qdrant\start-qdrant.ps1
Invoke-RestMethod http://127.0.0.1:6333/healthz
Invoke-RestMethod http://127.0.0.1:6333/collections/sky_knowledge
```

`status=green`、`points_count=13` 表示正常。

停止：

```powershell
$p = Get-Content D:\qdrant\qdrant.pid -ErrorAction SilentlyContinue
if ($p) { Stop-Process -Id $p -Force }
```

## 3. 开机自启

计划任务 `Qdrant Server` 的 ONLOGON 方式被系统拒绝（Access denied），当前使用**用户登录启动目录**：

```text
C:\Users\HP\AppData\Roaming\Microsoft\Windows\Start Menu\Programs\Startup\Qdrant Server.cmd
```

登录后执行 `start-qdrant.ps1`，已运行则直接退出。

如果以后拿到管理员权限，可改成 Windows 服务（NSSM）：

```powershell
nssm install qdrant "D:\qdrant\qdrant.exe" "--config-path" "D:\qdrant\config\config.yaml"
nssm set qdrant AppDirectory "D:\qdrant"
nssm set qdrant Start SERVICE_AUTO_START
nssm start qdrant
```

## 4. 快照备份

脚本：`D:\qdrant\backup-qdrant.ps1`  
计划任务：`Qdrant Snapshot`，每天 02:30。  
备份目录：`D:\qdrant\backups`，保留 7 天。  
日志：`D:\qdrant\logs\backup.log`。

手动执行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File D:\qdrant\backup-qdrant.ps1
Get-ChildItem D:\qdrant\backups
```

流程：POST snapshot → `curl` 下载到本地 → 删除服务端快照 → 清理 7 天前文件。

注意：当前 collection 只有 13 个点，但 Qdrant 快照约 386MB，这是 Qdrant 快照格式的正常体积；7 天约 2.7GB，磁盘不足时把 `$keepDays` 调小。

## 5. 恢复

1. 停后端 8080；
2. 停 Qdrant；
3. 清空 `D:\qdrant\storage\collections\sky_knowledge`（先整目录备份）；
4. 启动 Qdrant；
5. 用快照恢复（本地上传方式）：

```powershell
$snapshot = "D:\qdrant\backups\sky_knowledge-20261206-165233.snapshot"
& curl.exe -sS -X POST `
  "http://127.0.0.1:6333/collections/sky_knowledge/snapshots/upload?priority=snapshot" `
  -F "snapshot=@$snapshot"
```

6. 确认 `points_count=13`；
7. 启动后端，调用 `/admin/rag/stats` 确认 `ready=true`。

## 6. 应用配置

`sky-server/src/main/resources/application-dev.yml`：

```yaml
sky:
  qdrant:
    host: ${QDRANT_HOST:127.0.0.1}
    grpc-port: ${QDRANT_GRPC_PORT:6334}
    collection: ${QDRANT_COLLECTION:sky_knowledge}
```

`QdrantConfig` 用这些值创建 `QdrantClient` + `QdrantVectorStore`；`initializeSchema=true` 会自动建 collection。

## 7. 版本说明

Java 客户端 `spring-ai-qdrant-store` 当前带 Qdrant client 1.13.0，服务端 1.20.2，启动会有 minor 版本 warning；major 相同，当前读写/检索正常。若生产要求严格一致，把服务端固定到 1.13.x，或在 POM 显式升级 Qdrant Java client。

## 8. 故障排查

| 现象 | 处理 |
|---|---|
| 8080 启动报 Qdrant 连接失败 | 先起 `D:\qdrant\qdrant.exe`，再起后端 |
| `/admin/rag/stats` 的 ready=false | 看后端日志 `Qdrant VectorStore rebuilt`，确认 collection |
| 备份失败 | 看 `D:\qdrant\logs\backup.log`；确认 6333 健康、磁盘空间 |
| 端口占用 | `Get-NetTCPConnection -LocalPort 6333` 找 PID |
