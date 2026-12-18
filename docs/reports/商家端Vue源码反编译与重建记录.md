# 商家端 Vue 源码反编译与重建记录

日期：2026-12-18

## 目标

用户要求根据打包产物反编译获取商家端（Vue 2 + TypeScript）源码。

## 依据与发现

- `fly_takeout/nginx-1.20.2/html/sky/js/` 下存在 6 个 webpack source map：`404`、`app`、`chunk-vendors`、`dashboard`、`login`、`shopTable`。
- `.map` 的 `sourcesContent` 中 `webpack:///./src/` 共 251 个条目：39 个 `.vue?type=script&lang=ts`（原始 TS 源码）、39 个模板编译产物（`?vue&type=template`）、`.vue` 包装模块（含 `data-v-*` scopeId）、`*.png` 11 个、`*.scss/*.css` 5 个虚拟模块、`*.mp3` 2 个（base64 data URI）。
- source map 不保存模板原文，但保存了编译后的 `render/staticRenderFns`，可还原出等价页面。

## 产出

新工程：`D:\ai_delivery_platform\fly_takeout\merchant-admin-rebuilt`

- `src/`：39 个组件 = 原 `*.script.ts`（逐字恢复）+ `*.render.js`（原编译产物）+ 自动生成的 `.vue` 包装；另含 `router.ts`、`store/`、`utils/`、`api/`、`permission.ts` 等全部原始 TS；从 map 恢复 11 张图片和 2 个 mp3；补齐 `layout/components/index.ts`、`icons/components/index.ts`、`styles/variables.ts`、`src/config.json`、`main.build.ts`。
- `webpack.config.js` + `tsconfig.json` + `package.json`：Vue 2.6 + Element UI 2.15 + Webpack 5 + ts-loader 4.9；`publicPath` 可用 `PUBLIC_PATH` 覆盖；用 `process/browser` 垫片解决 `path` 模块。
- `deploy-index.html`：引用现有 `html/sky/css/*.css` 与 `js/app.js` 的部署入口。
- `README.md`：构建、部署、限制说明。

## 验证结果

- 构建：`npm run build` 成功（`dist/js/app.js` 约 2.39MB）。
- 无头浏览器（Edge CDP）验证（临时部署到 `/rebuilt/`，验证后已清理该临时目录）：
  - 登录页正常渲染，无异常；
  - 用 `admin / Zhenxiang@2026!` 登录成功并跳转 `#/dashboard`；
  - 仪表盘接口全部 200；
  - `#/order`、`#/dish`、`#/setmeal`、`#/category`、`#/statistics`、`#/employee` 六个页面均正常渲染，**异常数 0**；
  - 截图：`logs/rebuilt_login4.png`、`logs/rebuilt_dashboard.png`、`logs/rebuilt_employee.png`。

## 遗留

- 原线上 `index.html` 还引用了 `js/voucher-admin.js`、`js/refund-admin-route.js`、`js/coupon-admin-route.js` 等运行时注入路由（团购核销/退款审批/优惠券管理），这些页面是补丁式注入，不在 source map 的 `router.ts` 中，重建包未包含。
- 原始 `.vue` 模板文本与 SCSS 源文件无法从 map 还原；当前复用原 `html/sky/css`。
- 重建包目前只在测试子路径验证，未覆盖线上 `html/sky/app*.js`，避免影响正在运行的系统。
