# 01 · 工程底座与认证授权

> 本章解决三件事：项目怎么组织、接口怎么统一、人怎么证明“我是谁、我能干什么”。

---

## 1. 模块目标与边界

- 把老 `sky-take-out` 从 Spring Boot 2.7.3 迁到 **3.5 + Java 21**。
- 建立模块化单体的包边界，避免“一个大 Controller 调所有 Mapper”。
- 统一 API 响应、异常、日志、traceId、幂等、分页、金额、时间格式。
- 完成四类身份的认证与授权：`CUSTOMER`、`MERCHANT`、`RIDER`、`OPS`。
- 为后续交易、履约、AI 模块提供安全上下文（当前用户、门店、角色、权限）。

**不负责**：具体业务规则（订单状态、库存扣减），只提供底座能力。

---

## 2. 架构与包边界

推荐包结构（按领域，不按技术分层堆）：

```text
com.zhenxiang
  common        # 返回体、异常、工具、上下文、幂等、日志
  auth          # 登录、JWT、RBAC、数据域
  catalog       # 门店、分类、菜品、SKU、库存
  trade         # 购物车、订单、支付、优惠券
  fulfillment   # 商家接单、骑手、派单、轨迹
  ai            # 模型网关、RAG、Agent、评测
  ops           # AgentOps、审批、Trace 查询
```

依赖规则：

- `controller → application → domain ← infrastructure`
- 跨模块只调 `application` 接口，不直接调对方 Mapper。
- `domain` 不依赖 Spring、不依赖 MyBatis。
- `common` 不反向依赖业务模块。

**为什么不是微服务？**  
2C2G 内存、单人维护、事务边界都在订单/库存上。模块化单体可以先保证正确性，等团队和流量上来再按包边界拆服务；面试时这是“有意识取舍”，不是“不会微服务”。

---

## 3. 功能清单

### 3.1 认证

- 员工（商家/运营）用户名密码登录。
- 顾客微信小程序 `code` 登录。
- 骑手手机号 + 密码登录。
- Access Token 签发、Refresh Token 轮换、登出、踢下线。
- 登录失败限流、账号锁定、审计日志。

### 3.2 授权

- RBAC：账号 → 角色 → 权限。
- 数据域：商家只能看自己门店；骑手只能看自己的任务；顾客只能看自己的订单。
- 方法级权限：`@PreAuthorize("hasAuthority('order:accept')")`。
- 管理端操作审计：谁、何时、对什么、改了什么。

### 3.3 工程底座

- 统一返回体、全局异常、参数校验。
- traceId 贯穿 HTTP / MQ / AI 调用。
- 幂等组件（供下单、支付、退款复用）。
- OpenAPI 文档、Flyway 迁移、Docker profile。

---

## 4. 接口清单

Base：`/api/v1`。除标注 public 外，均需 `Authorization: Bearer <token>`。

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/auth/staff/login` | public | 商家/运营登录，返回 access/refresh |
| POST | `/auth/customer/wechat` | public | 微信 `code` 登录 |
| POST | `/auth/rider/login` | public | 骑手登录 |
| POST | `/auth/refresh` | refresh token | 轮换 access/refresh |
| POST | `/auth/logout` | 登录态 | 当前 jti 加入黑名单 |
| GET | `/auth/me` | 登录态 | 当前账号、角色、权限、门店 |
| GET | `/admin/accounts` | `account:read` | 账号列表 |
| POST | `/admin/accounts` | `account:write` | 创建员工/骑手 |
| PUT | `/admin/accounts/{id}/roles` | `account:write` | 分配角色 |
| GET | `/admin/audit-logs` | `audit:read` | 审计日志 |

请求示例：

```json
POST /api/v1/auth/staff/login
{ "username": "admin", "password": "******" }

200
{
  "code": 0,
  "message": "OK",
  "data": {
    "accessToken": "eyJ...",
    "refreshToken": "rft_...",
    "expiresIn": 900,
    "account": { "id": 1, "name": "管理员", "roles": ["MERCHANT_ADMIN"] }
  },
  "traceId": "..."
}
```

---

## 5. 数据模型

```sql
sys_account(
  id, account_type, username, password_hash, phone, openid,
  nickname, status, last_login_at, created_at, updated_at
)

sys_role(id, code, name)

sys_permission(id, code, name, module)

sys_account_role(account_id, role_id)
sys_role_permission(role_id, permission_id)

store_staff(store_id, account_id, role_code)

audit_log(
  id, account_id, action, resource_type, resource_id,
  before_json, after_json, ip, trace_id, created_at
)

idempotency_record(
  id, account_id, endpoint, idem_key, request_hash,
  status, response_json, expire_at,
  UNIQUE(account_id, endpoint, idem_key)
)
```

索引要点：

- `sys_account(username)` 唯一；`openid` 唯一。
- `store_staff(account_id, store_id)` 唯一。
- `audit_log(account_id, created_at)`、`audit_log(trace_id)`。
- `idempotency_record(expire_at)` 用于清理。

---

## 6. 核心链路

### 6.1 员工登录

```text
POST /auth/staff/login
  → 限流（IP + username）
  → 查账号（status=ACTIVE）
  → BCrypt.matches
  → 查角色/权限/门店
  → 生成 access(15m) + refresh(7d)
  → refresh 哈希存 Redis/DB
  → 返回 token + 用户信息
```

### 6.2 微信登录

```text
uni.login() → code
  → 后端调 jscode2session（appid + secret + code）
  → 得到 openid / session_key
  → 按 openid 查或建 CUSTOMER
  → 签发 JWT
```

注意：

- `session_key` **不能**返回给前端。
- `code` 一次性，失败要重新 `uni.login`。
- 不要信任前端传的 `openid`。
- 小程序请求域名必须 HTTPS 且已备案；开发期可在开发者工具关闭域名校验。

### 6.3 Refresh Token 轮换

```text
POST /auth/refresh { refreshToken }
  → 校验签名/过期/类型=refresh
  → 查 Redis 中该 jti 是否存在
  → 不存在：判定为重放，吊销该账号全部 refresh
  → 存在：删除旧 jti，签发新 access + 新 refresh
```

这能防“refresh token 被窃取后长期使用”；面试官很爱问。

### 6.4 登出

- Access Token 无状态，不能立刻失效；把 `jti` 写入 Redis 黑名单，TTL = 剩余有效期。
- Refresh Token 直接删除。
- 高风险操作（改密码、改角色）强制该账号全部下线。

---

## 7. 知识点详解

### 7.1 JWT 的结构与边界

JWT 由 `header.payload.signature` 三段组成。Payload 只做“签名防篡改”，**不是加密**，不能放密码、手机号、身份证。

Spring Security 中建议：

- Access Token：15 分钟，放内存（Pinia），不放 localStorage。
- Refresh Token：7 天，Web 端放 `HttpOnly + Secure + SameSite=Lax` Cookie；小程序放 storage。
- Claims：`sub`（账号 id）、`typ`（access/refresh）、`roles`、`storeIds`、`jti`、`exp`。
- 签名：HS256 足够单体项目；多服务可用 RS256。

**为什么不能只靠 JWT 里的 roles？**  
角色变更后旧 token 仍有效。解决：短有效期 + 关键操作查库/缓存 + 版本号 `tokenVersion`。

### 7.2 Spring Security 6 的配置方式

Spring Security 5 的 `WebSecurityConfigurerAdapter` 已移除，改为 `SecurityFilterChain` Bean：

```java
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

  @Bean
  SecurityFilterChain filterChain(HttpSecurity http, JwtAuthFilter jwtFilter) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .cors(Customizer.withDefaults())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth
            .requestMatchers("/api/v1/auth/**", "/actuator/health").permitAll()
            .requestMatchers("/api/v1/admin/**").hasAnyRole("MERCHANT", "OPS")
            .anyRequest().authenticated())
        .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }
}
```

JWT 过滤器只做三件事：解析、校验、写入 `SecurityContext`；不要在里面查大量业务数据。

```java
public class JwtAuthFilter extends OncePerRequestFilter {
  protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                  FilterChain chain) throws IOException, ServletException {
    String token = bearer(req);
    if (token != null && jwtService.valid(token)) {
      var auth = jwtService.toAuthentication(token);
      SecurityContextHolder.getContext().setAuthentication(auth);
    }
    chain.doFilter(req, res);
  }
}
```

方法级权限：

```java
@PreAuthorize("hasAuthority('order:accept')")
@PostMapping("/merchant/orders/{id}/accept")
public ApiResponse<Void> accept(@PathVariable Long id) { ... }
```

### 7.3 RBAC 与数据域

RBAC 只回答“能不能做某个操作”，数据域回答“能对哪些数据做”。

- 权限码：`order:read`、`order:accept`、`menu:write`、`ops:trace:read`。
- 角色：`CUSTOMER`、`RIDER`、`MERCHANT_STAFF`、`MERCHANT_ADMIN`、`OPS`。
- 数据域：从 token 取 `storeIds`，在 Service/SQL 强制拼接；**绝不信任前端传的 storeId**。

```java
Long storeId = StoreContext.requireCurrentStore();
orderMapper.findByIdAndStore(id, storeId); // SQL 必须带 store_id
```

常见漏洞：只校验角色，不校验资源归属 → 商家 A 能操作商家 B 的订单（水平越权）。

### 7.4 统一返回与全局异常

```java
public record ApiResponse<T>(int code, String message, T data, String traceId) {
  public static <T> ApiResponse<T> ok(T data) {
    return new ApiResponse<>(0, "OK", data, TraceContext.currentId());
  }
}
```

```java
@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(BizException.class)
  public ResponseEntity<ApiResponse<Void>> biz(BizException e) {
    return ResponseEntity.status(e.httpStatus())
        .body(ApiResponse.fail(e.code(), e.getMessage()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> valid(MethodArgumentNotValidException e) {
    String msg = e.getBindingResult().getFieldErrors().stream()
        .map(f -> f.getField() + " " + f.getDefaultMessage())
        .collect(Collectors.joining("; "));
    return ResponseEntity.badRequest().body(ApiResponse.fail("PARAM_INVALID", msg));
  }
}
```

原则：

- 业务异常可预期，用 `BizException`；系统异常打 error 日志 + 500，不把堆栈返回前端。
- 每个响应带 `traceId`，前端报错时可直接定位。
- 参数校验用 `@Valid` + Jakarta Validation，不在 Controller 手写 if。

### 7.5 幂等组件（重点）

**问题**：用户连点两次“提交订单”、支付回调重试、网络超时重发，都会产生重复订单/重复退款。

方案：`Idempotency-Key` + 数据库唯一索引 + 状态机。

```text
请求头 Idempotency-Key: 8f3c...
  → 计算 request_hash
  → 尝试插入 idempotency_record(status=PROCESSING)
      ├─ 唯一键冲突：查已有记录
      │    ├─ COMPLETED：直接返回缓存的 response
      │    ├─ PROCESSING：返回 409 或短轮询
      │    └─ FAILED：允许重试（同 key 更新）
      └─ 插入成功：执行业务，完成后写 response + COMPLETED
```

```java
@Around("@annotation(idempotent)")
public Object around(ProceedingJoinPoint pjp, Idempotent idempotent) throws Throwable {
  String key = IdempotencyContext.requireKey();
  String hash = IdempotencyContext.requestHash();
  var existing = repo.tryStart(key, hash);
  if (existing.isCompleted()) return existing.response();
  if (existing.isProcessing()) throw new BizException("BIZ_DUPLICATE_REQUEST");
  Object result = pjp.proceed();
  repo.complete(key, result);
  return result;
}
```

注意：

- 幂等 key 必须绑定账号 + 接口，防止跨用户撞 key。
- `request_hash` 防止“同 key 不同请求”。
- 记录要有过期时间（如 24h），定时清理。
- 支付回调不能只靠前端 key，必须验签 + 订单状态机 + 唯一流水号。

### 7.6 traceId 与日志

- 入口 Filter 生成/透传 `X-Trace-Id`，写入 MDC。
- 日志格式 JSON：`timestamp, level, traceId, accountId, path, message`。
- 调用外部服务（LLM、支付、地图）把 traceId 放进 header。
- 不要把手机号、地址、token 全量打印；脱敏。

### 7.7 老项目 2.7.3 → 3.5 迁移清单

| 项 | 变化 |
|---|---|
| Servlet/Validation | `javax.*` → `jakarta.*` |
| Security | 5 → 6，`WebSecurityConfigurerAdapter` 删除 |
| Swagger | Springfox/Knife4j 旧版 → springdoc-openapi |
| Redis 配置 | `spring.redis.*` → `spring.data.redis.*` |
| MyBatis | starter 3.x，注意 `@MapperScan` |
| Druid | 1.2.x 兼容 Boot 3 |
| JWT | jjwt 0.12.x API 变化 |
| 测试 | JUnit 5 + Spring Boot Test 3.5 |

迁移策略：单独分支 → 先让应用启动 → 再跑测试 → 最后改业务；不要和 AI 功能混在一个 PR。

---

## 8. 企业实践与常见坑

- 管理端 refresh token 用 HttpOnly Cookie；不要放 localStorage（XSS 可直接偷）。
- 登录接口必须限流 + 失败计数；防撞库。
- 密码 BCrypt cost 10–12；不要 MD5。
- 权限码集中管理，别在 Controller 里散落字符串。
- 审计日志异步写，失败不能影响主流程。
- 多端 token 加 `aud`，防止用户 token 调商家接口。
- 小程序 `code` 登录要处理“新用户注册”和“老用户绑定手机号”两条路径。

---

## 9. 验收标准

- 未登录 401、无权限 403、跨门店访问 403。
- access 过期能自动 refresh；refresh 重放会被吊销。
- 同一 `Idempotency-Key` 重复提交只产生一条记录。
- 所有错误响应包含 `code/message/traceId`。
- OpenAPI 页面可调试全部接口。
- 审计日志能查到“谁改了哪个订单”。

## 10. 面试追问

1. JWT 和 Session 怎么选？JWT 注销怎么做？
2. Refresh Token 为什么要轮换？被偷了怎么办？
3. RBAC 和 ABAC 的区别？数据域怎么做？
4. 水平越权怎么防？只靠前端隐藏按钮够吗？
5. 幂等 key 放前端生成还是后端生成？过期怎么清理？
6. Spring Security 6 的过滤器链执行顺序？
7. 老系统升级 Boot 3 最大坑是什么？
