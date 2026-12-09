# Boot 3.5 + Spring AI 迁移完成报告

> 版本：v1.0 · 2026-12-06  
> 目标：把原 Spring Boot 2.7.3 工程升级到 Java 17 + Boot 3.5.15，并接入 Spring AI 1.1.8 的工具调用。  
> 结论：**核心迁移与回归已完成，正式目录已替换；RAG 仍是自建混合检索，未迁 VectorStore。**

---

## 1. 最终状态

| 项 | 值 |
|---|---|
| 工程目录 | `D:\ai_delivery_platform\sky-take-out` |
| Spring Boot | 3.5.15 |
| Java | 17.0.12（`D:\jdk17`） |
| Spring AI | 1.1.8 |
| 后端端口 | 8080 |
| 后端进程 | `java -jar`，PID 28856 |
| H5 | `web-user`，8090，PID 27096 |
| Nginx | 80，`/api` → `127.0.0.1:8080/admin/` |
| 数据库 | VM MySQL `192.168.40.133:3306/sky_take_out` |
| Redis | `127.0.0.1:6379` |

---

## 2. 备份

替换前的完整源码：

```text
C:\Users\HP\AppData\Local\Temp\sky-take-out-pre-boot3-20261206
```

更早的完整 zip：

```text
C:\Users\HP\AppData\Local\Temp\sky-take-out-boot2-backup-20261206-1429.zip
```

`.git` 已保留在正式目录中，历史提交未破坏。

---

## 3. 依赖与源码迁移

### 3.1 POM

- parent：`2.7.3` → `3.5.15`
- `java.version`：`17`
- 新增 `spring-ai-bom:1.1.8`
- `sky-server` 新增：
  - `spring-ai-starter-model-openai`
  - `spring-boot-starter-validation`
- MyBatis：`3.0.4`
- Druid：`1.2.24`，artifact 改 `druid-spring-boot-3-starter`
- PageHelper：`2.1.0`
- Knife4j：`4.5.0`，artifact 改 `knife4j-openapi3-jakarta-spring-boot-starter`
- JJWT：`0.12.6`
- POI：`5.4.1`
- MySQL：`com.mysql:mysql-connector-j`
- 移除：jaxb-api、重复 websocket、Springfox `Docket`

### 3.2 源码

- `javax.servlet` / `javax.validation` / `javax.websocket` / `javax.annotation` → `jakarta.*`
- 删除 Swagger 2 注解（`@Api`、`@ApiModel` 等）
- `JwtUtil` 改 JJWT 0.12 API：
  - `Jwts.builder().claims().signWith(key).expiration().compact()`
  - `Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload()`
- 原 `itcast` 仅 48bit，JJWT 0.12 要求 HS256 ≥256bit，因此改为 `SHA-256(secret)` 派生密钥。
- 新增 `HealthController`：`GET /` 返回应用/Java 版本。

### 3.3 配置

```yaml
server:
  port: 8080

spring:
  ai:
    openai:
      api-key: ${DEEPSEEK_API_KEY:...}
      base-url: https://api.deepseek.com
      model: deepseek-chat
```

H5 `manifest.json` 的 `/api` 代理已恢复为 `http://127.0.0.1:8080`。

---

## 4. Spring AI 接入

### 4.1 新增类

```text
sky-server/src/main/java/com/sky/ai/agent/SpringAiTools.java
sky-server/src/main/java/com/sky/ai/agent/SpringAiAgent.java
```

`SpringAiTools` 把 4 个读工具暴露为 `@Tool`：

```text
searchMenu
recommendCombo
getCart
getLatestOrder
```

用户身份通过 `ToolContext` 传递：

```java
.toolContext(Map.of("userId", userId))
```

### 4.2 调用方式

```java
ChatClient.create(chatModel)
    .prompt()
    .system(systemPrompt)
    .user(message)
    .tools(tools)
    .toolContext(Map.of("userId", userId))
    .call()
    .content();
```

### 4.3 回退

`SpringAiAgent` 失败时回退原 `AgentLoop`；`AgentLoop` 仍保留，不是删除。

### 4.4 实测

```text
推荐招牌菜
intent=agent, mode=llm
tools=[searchMenu, searchMenu]
日志：SpringAiAgent answerLength=295, tools=2
```

“用一句话解释计算机网络”可由模型正常回答，不再被“只答外卖”的 prompt 限制死。

---

## 5. 回归结果

### 5.1 后端

| 接口 | 结果 |
|---|---|
| `GET /` | 200，`java 17.0.12 / UP` |
| `POST /api/employee/login` | 200，`code=1` |
| `/admin/group/voucher/logs` | 200，total=5 |
| `/admin/category/list` | 200，9 条 |
| `/admin/dish/page` | 200，27 条 |
| `/admin/setmeal/page` | 200，6 条 |
| `/user/ai/chat` | 200，`intent=agent` |

### 5.2 商户端

以下路由均可打开，无 404：

```text
#/dashboard
#/order
#/dish
#/setmeal
#/category
#/employee
#/voucher
```

### 5.3 H5 用户端

| 场景 | 结果 |
|---|---|
| AI 对话 / 招牌菜 | 通过 |
| 3 人 100 元不吃辣组合 | 通过（草鱼 68 + 圆白菜 18 + 馒头 1） |
| 组合加购 → 订单页 | 通过 |
| 提交订单 87 | ¥90 |
| 模拟支付 | `status=2, pay_status=1` |
| 团购下单 86 | ¥98 |
| 团购支付 | `status=2, pay_status=1`，券 `GXSD737296X` |

---

## 6. 已知限制

1. **RAG 没有迁 Spring AI VectorStore**  
   仍是 `ai_knowledge_chunk` 存 1024 维向量 + BM25 + RRF，Java 进程内检索。

2. **ChatMemory 没有迁 Spring AI**  
   仍手写 `ai_message` 最近 6 条。

3. **商户端是构建产物**  
   没有 Vue 源码，只能 patch；没有做完整自动化 UI 测试。

4. **JWT 密钥派生变了**  
   旧 token 全部失效，H5 演示 token 已更新；其他端需要重新登录。

5. **支付仍是模拟**  
   没有接真实微信支付。

---

## 7. 回滚

```powershell
# 1. 停 8080
Get-NetTCPConnection -LocalPort 8080 -State Listen |
  Select-Object -ExpandProperty OwningProcess -Unique |
  ForEach-Object { Stop-Process -Id $_ -Force }

# 2. 恢复源码
robocopy "C:\Users\HP\AppData\Local\Temp\sky-take-out-pre-boot3-20261206" `
  "D:\ai_delivery_platform\sky-take-out" /MIR /XD .git .idea target

# 3. 用 Java 8/17 重建
mvn -f "D:\ai_delivery_platform\sky-take-out\pom.xml" -DskipTests package

# 4. 启动
java -jar "D:\ai_delivery_platform\sky-take-out\sky-server\target\sky-server-1.0-SNAPSHOT.jar"
```

---

## 8. 一句话总结

> 已把正式工程迁到 Spring Boot 3.5.15 + Java 17，并用 Spring AI 1.1.8 的 `ChatClient + @Tool + ToolContext` 接管 AI 工具调用；后端、商户端核心路由、H5 AI 下单/支付/团购均已回归，备份和回滚路径保留。
