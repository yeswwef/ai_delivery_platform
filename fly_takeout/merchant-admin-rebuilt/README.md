# 商家端 Web（Vue 2 + TypeScript）反编译重建工程

本工程由 `fly_takeout/nginx-1.20.2/html/sky/js/*.map` 中的 source map 恢复而来，是"真香外卖"商家管理端（原 `html/sky` 打包产物）的可再次构建版本。

## 来源与恢复范围

- **原始 TS 源码**：从 source map 的 `sourcesContent` 原样恢复全部 39 个组件的 `<script lang="ts">`（`*.script.ts`，含 `router.ts`、`store/modules/*.ts`、`utils/*.ts`、`api/*.ts`、`permission.ts` 等）。
- **Vue 模板**：source map 不含模板原文，只有编译后的 `render/staticRenderFns`（`*.render.js`），因此为每个 `*.script.ts` 生成同名 `.vue` 包装模块，把 script 与 render 组合起来（并恢复原 scopeId 对应的 `data-v-*`）。行为与线上一致。
- **样式**：原 SFC 样式已编译进 `html/sky/css/*.css`，本工程直接复用；`styles/variables.ts` 按原 SCSS 变量恢复（配合侧边栏 JS 使用）。`deploy-index.html` 中已引用 7 个现有 CSS 文件（含 `voucher-admin.css`，供团购核销页使用）。
- **静态资源**：从 source map 中解码恢复 11 张图片/图标及 2 个 mp3（`src/assets/`），构建时输出到 `dist/assets`、`dist/media`。
- **补齐的缺失文件**：`layout/components/index.ts`、`icons/components/index.ts`、`src/config.json`、`src/styles/variables.ts`、`src/main.build.ts`（去掉已编译进全局 CSS 的样式导入）。

## 目录结构

```
merchant-admin-rebuilt/
├── package.json / package-lock.json / tsconfig.json / webpack.config.js
├── deploy-index.html      # 部署到 html/sky 根目录时替换 index.html 的入口模板
├── dist/                  # 当前构建产物（publicPath=/）
└── src/
    ├── *.script.ts + *.render.js + *.vue   # 源码 + 编译渲染函数 + 生成的包装组件
    ├── assets/           # 从 source map 恢复的图片/音频
    ├── api/ store/ utils/ router.ts permission.ts ...
    └── main.build.ts     # 构建入口
```

## 构建

环境：Node.js >= 18（本机为 Node 24 + npm 11）。

```powershell
cd D:\ai_delivery_platform\fly_takeout\merchant-admin-rebuilt
npm install --registry=https://registry.npmmirror.com
npm run build
```

默认 `publicPath` 为 `/`；如需在子路径（例如 `/rebuilt/`）验证，可设置 `PUBLIC_PATH=/rebuilt/` 后构建。

## 部署（当前线上 html/sky）

1. 备份 `fly_takeout/nginx-1.20.2/html/sky/index.html` 与 `js/app*.js`。
2. 将 `dist/*` 复制到 `html/sky/`（会生成 `html/sky/js/app.js`、`js/*.app.js`、`assets/`、`media/`）。
3. 用 `deploy-index.html` 作为 `html/sky/index.html`。它引用了现有的全局 CSS（`css/chunk-vendors.*.css`、`css/app.*.css`、`css/404.*.css`、`css/dashboard.*.css`、`css/login.*.css`、`css/shopTable.*.css`），无需重新编译样式。

> 说明：原线上 `js/app.d0aa4eb3.js` 曾通过运行时补丁注入 `voucher`（团购核销）、`refund`（退款审批）、`coupon`（优惠券管理）三个路由。现已在重建工程内正式补齐：`src/views/voucher/index.ts`（组件由 `voucher-admin.js` 迁入）、`src/views/refund/index.ts` 与 `src/views/coupon/index.ts`（iframe 嵌入 `html/sky/refund-admin.html`、`coupon-admin.html`），并在 `src/router.ts` 加入三条路由 + 侧边栏菜单；`index.html` 额外引入 `css/voucher-admin.css`。开发模式下已把 `refund-admin.html`、`coupon-admin.html` 复制到 `dev-public/`，8091 也能直接打开这两个嵌入页。

## 验证（无头浏览器 + 线上接口）

在临时子路径 `/rebuilt/` 部署后，用 Edge 无头浏览器（CDP）执行：

- 打开登录页：正常渲染，`#/login`，无控制台异常。
- 用 `admin / Zhenxiang@2026!` 登录 → 跳转 `#/dashboard`，接口全部 200：
  `employee/login`、`shop/status`、`workspace/businessData`、`workspace/overviewOrders`、`workspace/overviewSetmeals`、`workspace/overviewDishes`、`order/conditionSearch`、`order/statistics`。
- 逐页切换 `#/order`、`#/dish`、`#/setmeal`、`#/category`、`#/statistics`、`#/employee`：页面内容均正常，**控制台异常 0**。
- 截图：`logs/rebuilt_login4.png`、`logs/rebuilt_dashboard.png`、`logs/rebuilt_employee.png`。

## 已知限制

- 没有原始 `.vue` 模板文本和 SCSS 源文件；样式依赖线上 `html/sky/css`（部署时需保留）。
- 路由中的 `voucher/refund/coupon` 已补齐（团购核销逻辑来自原 `voucher-admin.js` 组件对象，退款审批/优惠券管理为 iframe 嵌入独立页，交互仍由 `html/sky` 下对应 HTML 承担）。
- 依赖版本为按源码 import 推断的兼容版本（Vue 2.6 + Element UI 2.15 + Webpack 5 + TS 4.9），不是原始 package.json 的精确版本。
- 浏览器端用 `process/browser` 垫片解决 `path` 模块对 `process` 的引用（仅构建环境）。
