# 06 · 多端前端、设计系统与部署

> 四个端不等于四套技术栈。原则：**管理端 Vue 3，用户/骑手 uni-app，设计体系统一，部署单机 Docker**。

---

## 1. 模块目标与边界

```text
商家端（Vue3）      用户端（uni-app H5/小程序）    骑手端（uni-app H5）
AgentOps（Vue3）     └──────────── 同一后端 /api/v1 ────────────┘
```

**边界**：

- 负责页面、交互、状态、请求封装、实时连接、构建部署。
- 不把业务规则写在前端；金额/状态/权限以后端为准。
- 不追求原生 App；先 H5 + 微信小程序。
- 不做微前端；单仓库多应用，按目录拆分。

---

## 2. 端与职责

| 端 | 技术 | 用户 | 核心页面 |
|---|---|---|---|
| 商家端 | Vue 3 + Vite + Element Plus + Pinia | 商家/店长 | 工作台、订单、菜单、库存、券、评价、报表 |
| 用户端 | uni-app（Vue 3） | 消费者 | 首页、AI 管家、点餐、拼单、订单跟踪、我的 |
| 骑手端 | uni-app（Vue 3） | 骑手 | 任务大厅、任务详情、取送、异常、收入 |
| AgentOps | Vue 3 + Vite + Element Plus | 管理员/运营 | Trace、审批、评测、知识库、模型路由 |

---

## 3. 页面与路由

### 3.1 商家端

```text
/login
/dashboard                 今日数据、订单概览、菜品总览
/order                     订单列表（待接单/待派送/已完成/已取消）
/order/:id                 订单详情、接单/拒单/出餐
/dish                      菜品管理（分类、上下架、规格）
/dish/:id/edit             编辑菜品
/setmeal                   套餐管理
/stock                     库存调整、售罄
/coupon                    优惠券模板
/review                    评价/差评回复
/report                    营业报表
/settings                  门店营业状态、自动接单
```

### 3.2 用户端

```text
pages/home/index           超级入口、AI 场景、附近好店
pages/ai/index             AI 管家对话
pages/menu/index           门店菜单/点餐
pages/group/index          拼单房间
pages/order/index          订单列表
pages/track/index          履约跟踪
pages/my/index             我的/会员/偏好
pages/address/index        地址
pages/pay/index            支付
pages/after-sales/index    售后
```

### 3.3 骑手端

```text
pages/login/index
pages/tasks/index          任务大厅（附近待接）
pages/task/index           任务详情（到店/取餐/送达）
pages/route/index          路线/导航
pages/exception/index      异常上报
pages/income/index         今日收入
pages/profile/index        我的
```

### 3.4 AgentOps

```text
/runs                      Agent Run 列表
/runs/:id                  步骤回放/Trace
/approvals                 审批队列
/kb                        知识库文档/分块
/evals                     评测集/报告
/models                    模型路由/健康
/usage                     Token/费用
```

---

## 4. 前后端契约

### 4.1 统一响应

```json
{ "code": 0, "message": "ok", "data": {}, "traceId": "..." }
```

- `code=0` 成功；业务错误用 4xxxx；HTTP 状态码语义化（400/401/403/404/409/429/500）。
- 分页：`{page,size,total,list}`。
- 时间：ISO-8601 带时区；金额：整数分。
- 幂等：写接口带 `Idempotency-Key`。
- 追踪：响应头 `X-Trace-Id`，前端错误上报带上。

### 4.2 认证

- 登录返回 `accessToken`（15–30 分钟）+ `refreshToken`（7–30 天）。
- access 放内存/Pinia；refresh 放 HttpOnly Cookie（Web）或安全存储（小程序）。
- 401 → 单飞刷新 → 重放原请求；刷新失败跳登录。
- 禁止把 token 放 URL/日志。

### 4.3 错误码

```text
0        成功
40001    参数错误
40101    未登录/过期
40301    无权限
40401    资源不存在
40901    状态冲突（重复接单/重复支付）
42901    限流
50001    系统错误
```

前端按 `code` 映射文案，不直接展示后端异常堆栈。

---

## 5. 核心链路

### 5.1 请求封装

```ts
// utils/request.ts
const instance = axios.create({ baseURL: import.meta.env.VITE_API_BASE, timeout: 15000 });

instance.interceptors.request.use((config) => {
  const token = useAuthStore().accessToken;
  if (token) config.headers.Authorization = `Bearer ${token}`;
  config.headers['X-Trace-Id'] = crypto.randomUUID();
  return config;
});

instance.interceptors.response.use(
  (res) => {
    const body = res.data;
    if (body.code !== 0) return Promise.reject(new BizError(body.code, body.message));
    return body.data;
  },
  async (err) => {
    if (err.response?.status === 401 && !err.config._retry) {
      err.config._retry = true;
      await authStore.refreshOnce();
      return instance(err.config);
    }
    return Promise.reject(err);
  }
);
```

要点：

- 刷新要“单飞”（并发 401 只发一次 refresh）。
- 重放要保留原 body/headers；上传请求不要盲目重放。
- 取消：路由切换/重复提交用 `AbortController`。

### 5.2 登录与权限

```text
登录页 → POST /auth/login → access/refresh
      → 拉 /auth/me（角色/权限/门店）
      → 动态路由（按 permission 过滤）
      → 进入工作台
```

- 前端路由守卫只做体验，后端必须再鉴权。
- 按钮级权限 `v-permission="'order:accept'"`。
- 门店切换后刷新数据域，清缓存。

### 5.3 SSE（AI 流式）

```ts
const res = await fetch('/api/v1/ai/chat/stream', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  body: JSON.stringify({ conversationId, message })
});
const reader = res.body!.getReader();
const decoder = new TextDecoder();
let buffer = '';
while (true) {
  const { done, value } = await reader.read();
  if (done) break;
  buffer += decoder.decode(value, { stream: true });
  // 按 \n\n 切 event，解析 data:
}
```

- 支持“停止生成”：`AbortController.abort()`。
- 断线重连：记录最后 `eventId`，带 `Last-Event-ID` 续传。
- Nginx 关闭缓冲：`proxy_buffering off;`。

### 5.4 WebSocket（订单/派单）

```ts
const ws = new WebSocket(`${WS_BASE}/ws/orders/${orderId}?token=${token}`);
ws.onmessage = (e) => applyEvent(JSON.parse(e.data));
ws.onclose = () => reconnectWithBackoff();
```

- 指数退避 1s/2s/4s/8s，上限 30s。
- 重连后先拉全量状态，再应用增量事件。
- 事件带 `eventId/version`，按序应用，重复丢弃。
- 心跳 ping/pong，30s 无响应重连。

### 5.5 地图与定位

- H5：高德/腾讯地图 JS SDK；小程序：`map` 组件 + `uni.getLocation`。
- 无 Key 降级：静态示意图 + 距离/ETA 文本，保证可演示。
- 骑手端：`uni.startLocationUpdate` 或定时 `getLocation`，5–10s 上报。
- 坐标系统一 GCJ-02；后端存储前确认坐标系。
- 隐私授权：首次使用弹窗说明，拒绝则只展示文本。

### 5.6 上传

```text
选择文件 → 前端校验类型/大小 → POST /files（multipart）
        → 后端存本地/对象存储 → 返回 URL
```

- 图片压缩（canvas/uni.compressImage）再传。
- 限制 5MB、jpg/png/webp。
- 上传进度/失败重试。
- 服务端校验 MIME，不信任扩展名。

---

## 6. 知识点详解

### 6.1 Vue 3 工程化

- Composition API + `<script setup>`，按 feature 组织。
- Pinia：auth、cart、order、ui 四个 store；不把所有状态塞一个。
- Vue Router：懒加载 `() => import()`；动态路由；404。
- Element Plus：按需引入，减少包体。
- Vite：`env` 分环境、代理、分包、gzip。

### 6.2 uni-app

- `pages.json` 配路由/tabBar/权限；`manifest.json` 配 appid。
- 条件编译：`#ifdef H5` / `#ifdef MP-WEIXIN`。
- `rpx` 适配；安全区 `env(safe-area-inset-bottom)`。
- 小程序不支持 DOM，避免直接操作 document。
- 分包：AI/订单等大模块放子包，主包 <2MB。

### 6.3 设计系统

- Design Token：颜色/字号/间距/圆角/阴影，CSS 变量 + TS 常量。
- 组件：Button/Input/Card/Tag/Modal/Toast/Empty/Skeleton。
- 状态：loading/empty/error/权限不足，四态齐全。
- 响应式：商家端 1280+，用户端 375/390，骑手端 375。
- 无障碍：对比度、点击区域 ≥44px、焦点态。

### 6.4 性能

- 路由懒加载、组件异步、图片懒加载/WebP。
- 长列表虚拟滚动（订单/菜品/日志）。
- 防抖/节流：搜索、位置上报、滚动。
- 缓存：菜单/门店/配置，SWR 或 TanStack Query。
- 首屏：骨架屏、关键 CSS 内联、预连接 API 域名。
- 包体：分析 `vite build --report`，去掉大依赖。

### 6.5 状态与数据流

- 服务端状态 vs 客户端状态分开；不要用 Pinia 存所有接口数据。
- 请求缓存 key：`['menu', storeId]`；失效用 invalidate。
- 乐观更新仅用于低风险操作（加购），失败回滚。
- 订单状态以服务端推送为准，前端不本地推断。

### 6.6 Nginx

```nginx
server {
  listen 80;
  server_name _;
  root /usr/share/nginx/html;
  index index.html;

  location / {
    try_files $uri $uri/ /index.html;
    add_header Cache-Control "no-cache";
  }
  location /assets/ {
    expires 30d;
    add_header Cache-Control "public, immutable";
  }
  location /api/ {
    proxy_pass http://app:8080/;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_read_timeout 90s;
  }
  location /api/v1/ai/chat/stream {
    proxy_pass http://app:8080/;
    proxy_buffering off;
    proxy_cache off;
    proxy_read_timeout 300s;
  }
  location /ws/ {
    proxy_pass http://app:8080/;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
  }
}
```

- SPA 必须 history fallback。
- 带 hash 的静态资源长缓存；index.html 不缓存。
- SSE 关闭缓冲；WS 升级头。
- gzip/brotli 开，图片/大文件交给对象存储。

### 6.7 Docker 与 2C2G

```dockerfile
FROM node:20-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
```

```yaml
services:
  mysql:
    image: mysql:8.4
    command: --innodb-buffer-pool-size=256M --max-connections=50
    mem_limit: 512m
  redis:
    image: redis:7-alpine
    command: redis-server --maxmemory 96mb --maxmemory-policy allkeys-lru
    mem_limit: 128m
  qdrant:
    image: qdrant/qdrant:v1.12.4
    mem_limit: 160m
  app:
    build: ./backend
    environment:
      JAVA_TOOL_OPTIONS: "-Xms256m -Xmx640m"
    mem_limit: 800m
  web:
    build: ./frontend
    ports: ["80:80"]
    mem_limit: 64m
```

- 加 2G swap，防 OOM。
- JVM `-XX:MaxRAMPercentage=70`、G1、`-Xss512k`。
- MySQL 连接池 10–20，别默认 100。
- 日志轮转，别把磁盘写满。
- 只暴露 80/443；MySQL/Redis/Qdrant 不对外。

### 6.8 CI/CD

```yaml
name: ci
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { java-version: '21', distribution: 'temurin' }
      - run: mvn -B verify
      - uses: actions/setup-node@v4
        with: { node-version: '20' }
      - run: npm ci && npm run build
```

- PR：编译 + 单测 + 前端 build + 评测（AI 变更）。
- main：构建镜像 → 推送 GHCR → SSH 部署/`docker compose pull && up -d`。
- 密钥放 GitHub Secrets，不进仓库。
- 部署后健康检查 `/actuator/health`，失败回滚。

### 6.9 可观测

- 前端错误：Sentry 或自建 `POST /client-errors`，带 traceId。
- 性能：Web Vitals（LCP/INP/CLS）。
- 后端：Micrometer + Prometheus + Grafana（可选）。
- 日志：JSON 结构化，traceId 贯穿前后端。
- 告警：5xx 率、P95、队列积压、磁盘/内存。

---

## 7. 企业实践与常见坑

- 不要把权限只做在前端路由；后端必须校验。
- 401 并发刷新要单飞，否则 refresh token 被轮换失效。
- SSE 不要用 axios（默认不支持流）；用 fetch。
- WebSocket 重连后必须拉全量，不能只等推送。
- 地图 Key 要限制域名/配额，防被盗刷。
- 小程序主包超 2MB 无法上传；提前分包。
- 静态资源缓存策略错会导致用户一直用旧版。
- Docker 内存不限制会拖垮 2C2G 整机。
- CI 构建放 GitHub Actions，别在 2C2G 上跑 Maven。
- 生产不要用 `latest` 镜像；固定版本。

---

## 8. 验收标准

- 商家端登录→接单→出餐全流程可用。
- 用户端 H5/小程序能浏览、加购、下单、看追踪。
- 骑手端能上线、抢单、取餐、送达、上报异常。
- Agent 流式回答首 token <2s，停止生成可用。
- 401 并发只刷新一次，刷新失败跳登录。
- 断网重连后订单状态自动恢复。
- 2C2G 上 Docker 全部服务稳定运行 24h，无 OOM。
- CI 在 PR 上跑通编译/测试/前端构建。
- 首屏 LCP <2.5s（4G 模拟）。

## 9. 面试追问

1. 四个端为什么不全用 Vue/React？
2. uni-app 和小程序原生怎么选？
3. 401 并发刷新怎么处理？
4. SSE 和 WebSocket 的工程差异？
5. 前端怎么保证订单状态不脏？
6. 2C2G 怎么部署这么多服务？
7. Nginx 怎么配 SSE/WS/SPA？
8. 静态资源缓存怎么设计？
9. 前端权限和后端权限怎么配合？
10. CI/CD 怎么做到可回滚？
