# Router Step 2：Tool 影子与灰度对齐说明

> 版本：v1.0（2026-12-12）  
> 目标：把 TOOL 路由从旧 if/else 拆到 ToolHandler，先影子对齐，再按工具族灰度，最后用 6×20 + 201 条回归验收。

## 1. 结论

| 项 | 结果 |
|---|---|
| Step 2.1 影子对比 50 条 | 50/50 = 100%，平均 28ms |
| Step 2.2 对齐规则 | 已落地本文件 |
| Step 2.3 分工具开关 | 已实现，store/menu 已开 |
| Step 2.4 灰度 | 门店 + 菜单已切；订单/购物车/配餐/下单未切 |
| Step 2.5 回归 | 201/201 = 100%；6×20 = 119/120，唯一失败为标签冲突 |

## 2. Tool 影子是什么

Router 判 `TOOL` 时：

```text
旧链路照常回答并返回给用户
同时后台执行 ToolHandler，把 route / intent / tool / answer / trace 写入 ai_run
只比较，不改变用户看到的答案
```

对比指标：

- route 是否一致；
- intent / tool 是否一致；
- 答案是否可用；
- 耗时是否增加。

这与“直接切 ToolHandler”不同。直接切会把未对齐的答案暴露给用户，这也是 201 条从 100% 跌到 55.72% 的原因。

## 3. 50 条影子对比

文件：

```text
docs/evals/router-tool-compare-50.json
docs/evals/router-tool-compare-50.md
```

结果：

```text
50/50 = 100%
平均分类+执行 28ms
```

## 4. 对齐规则（Step 2.2）

| 旧 intent/场景 | ToolHandler 执行 | 回答要求 | 结果字段 |
|---|---|---|---|
| STORE / STORE_INFO | `getStoreInfo` / `currentStore` | 门店名、地址、营业时间、配送费、起送 | `intent=storeInfo` |
| STORE_ATTRIBUTION | `attribution` | “这些菜属于当前门店” | `intent=storeAttribution` |
| STORE_MENU / MENU | `menu(storeId)` | 招牌/不辣/清蒸/在售列表，products 带 storeId | `intent=menu`，`tool=searchMenu` |
| ORDER / ORDER_STATUS | `getLatestOrder` | 订单号、状态、金额；不擅自退款 | `intent=order`，`tool=getLatestOrder` |
| ORDER_DETAIL | `getOrderDetail` | 订单菜品明细 | `intent=order`，`tool=getOrderDetail` |
| CART | `getCart` / `cart` | 购物车列表/金额 | `intent=cart` |
| ADD_ITEM | `searchMenu` + 确认卡 | 不直接加购，先确认 | `intent=cart` |
| COMBO | `recommendCombo` | 配餐卡 | `intent=combo` |
| PLACE_ORDER | 只出确认卡 | 不直接下单 | `intent=order` |

硬约束：

- 价格/库存/订单状态只来自工具，不让模型编；
- 写操作只出确认卡，不直接执行；
- 任何 Tool 结果缺少 `storeId` 直接拒绝；
- Tool 失败回退旧链路，不把异常暴露给用户。

## 5. 分工具开关（Step 2.3）

`AiRouterProperties.tools`：

```yaml
sky:
  ai:
    router:
      enabled: true
      shadow: false
      routes:
        tool: true
      tools:
        store: true
        menu: true
        order: false
        cart: false
        combo: false
        place-order: false
```

行为：

```text
routes.tool=true + tools.<族>=true  → 走 ToolHandler
routes.tool=true + tools.<族>=false → 返回 null，回旧链路
```

2026-12-12 当前只开：

```text
store=true
menu=true
```

订单/购物车/配餐/下单仍走旧链路。

## 6. 为什么订单没切

不是分类问题，是答案对齐问题：

- `我的订单到哪了`：ToolHandler 的 intent/tool 字段与旧断言不一致；
- 订单回答缺少旧链路的固定模板；
- 直接切会像 55.72% 那次一样，把未对齐答案暴露给用户。

先保持 `order=false`，等 answer/intent 对齐后再切。

## 7. 回归结果（Step 2.5）

### 201 条全量

```text
runNo：EV20261212111934
201 / 201 = 100%
```

### 6×20

```text
120 条：119 通过 = 99.17%
唯一失败：biz-143 “我要投诉”
期望 CLARIFY，实际 HANDOFF
```

判断：该条标签与安全策略冲突，投诉应转人工，实际 HANDOFF 合理；路由本身无缺陷。

## 8. 回滚

```yaml
sky.ai.router.routes.tool: false
```

或单工具：

```yaml
sky.ai.router.tools.menu: false
```

回滚后立即走旧链路，不需要改代码。

## 9. 剩余事项

1. 订单 ToolHandler 的 answer/intent 对齐，再切 `order=true`；
2. 购物车/配餐/下单写操作仍只出确认卡；
3. biz-143 标签修正；
4. Ops 影子报告展示 route 对比；
5. Step 3 拆 Direct/RAG/Handoff 前，保留 201 基线。
