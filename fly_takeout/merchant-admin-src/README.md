# 商家端 Vue 主站 · 源码恢复包

> 来源：`fly_takeout/nginx-1.20.2/html/sky/js/*.map` 中的 `sourcesContent`（webpack source map 内嵌了原始源码）  
> 恢复日期：2026-12-15

## 恢复结果

从 6 个 source map 中抽出 109 个源文件到 `src/`，覆盖路由 `src/router.ts` 里的**全部页面**（login / dashboard / dish / setmeal / category / orderDetails / statistics / employee / addDishtype / addSetmeal / addEmployee / 404）以及 store、api、utils、layout、components、icons 等模块。

| 类别 | 数量 | 说明 |
|---|---:|---|
| TS/JS 原文件 | 32 | `api/ store/ utils/ router.ts main.ts permission.ts` 等**完整原文** |
| Vue 组件脚本（`*.script.ts`） | 41 | 原 SFC 的 `<script lang="ts">` **完整原文**（含 class 装饰器） |
| Vue 渲染函数（`*.render.js`） | 41 | `vue-template-compiler` 编译出的 `render/staticRenderFns` |
| 其他 | 2 | `index.other.txt` 等模块包装代码 |
| 映射清单 | — | `recover-manifest.json`：provenance → 目标文件 |

另外，以下页面**本来就不是编译产物，是明文源码**（HTML + 内联 JS），无需恢复：

- `html/sky/ops.html`（AI 运营台）
- `html/sky/rag-admin.html`（知识库管理）
- `html/sky/coupon-admin.html`（优惠券管理）
- `html/sky/refund-admin.html`（退款审批）
- `html/sky/review-admin.html`（评价管理）
- `html/sky/store-accounts.html`（门店账号）

## 尚未恢复的部分

| 缺失 | 现状 | 补齐办法 |
|---|---|---|
| `.vue` 的 `<template>` 原文 | 只有编译后的 `render` 函数（可读但非模板） | ① 按 render 函数反推模板（组件少、可做）② 或从原课程/原仓库拿模板 |
| SCSS 源码 | 只有编译后的 7 个 CSS（`html/sky/css/`） | 直接用编译 CSS，或按类名重写 SCSS |
| 构建配置 | 无 `package.json`、`vue.config.js`、`tsconfig.json`、`public/index.html` | 按依赖清单重建脚手架（Vue 2 + TS + Element UI，见下） |
| 静态资源 | 不在此恢复包 | 都在 `html/sky/img/ media/ fonts/` |

从 `chunk-vendors` map 中可见的运行时依赖（用于重建 package.json）：

```
vue@2, vue-router@3, vuex@3, vue-property-decorator, vue-class-component,
vuex-module-decorators, element-ui, echarts, zrender, axios, moment,
js-cookie, nprogress, vue-area-linkage, md5, vue-svgicon, core-js, tslib
```

## 如何把它变成可运行工程（建议路线）

1. 用 Vue CLI 4 建立 TypeScript 项目（Vue 2 + 路由 + Vuex + ESLint/Babel），安装上表依赖 + `sass-loader`、`vue-template-compiler`。
2. 把本目录 `src/` 复制到工程的 `src/`；为每个组件建一个 `.vue`（或直接写 JS 组件）：
   ```ts
   // index.vue（示意）
   <script lang="ts" src="./index.script.ts"></script>
   import { render, staticRenderFns } from './index.render.js'
   export default { render, staticRenderFns }
   ```
   若不想写模板，可直接用 `render` 函数作为组件渲染函数，脚本类作为 `extends`。
3. `main.ts` 中引入 `../nginx-1.20.2/html/sky/css/app.*.css` 等 7 个样式文件（或按 `html/sky/index.html` 的引入顺序），`public/index.html` 参考 `html/sky/index.html`（`<div id="app">`）。
4. 配置 `@/` 别名到 `src/`，接口前缀按 `src/utils/request.ts` 的 `baseURL`（对应 nginx `/api/` → 后端 `/admin/`）。
5. 跑 `npm run build`，与现有 `html/sky` 产物比对验证（先比对登录、工作台、菜品管理 3 个页面）。

> 安全提示：生产环境保留 `.map` 会暴露完整源码。源码恢复完成后，建议删除 `html/sky/js/*.map` 并去掉对应 `//# sourceMappingURL=` 注释。

## 文件组织

```
merchant-admin-src/
├─ src/
│  ├─ api/        接口封装（原样）
│  ├─ components/ 通用组件（script + render）
│  ├─ icons/      图标注册
│  ├─ layout/     布局（Sidebar/Navbar/AppMain）
│  ├─ store/      Vuex 模块
│  ├─ utils/      request/cookies/validate 等
│  ├─ views/      页面（script + render，*.script.ts / *.render.js）
│  ├─ router.ts / main.ts / permission.ts / App.*
├─ recover-manifest.json  源文件映射
└─ README.md
```
