package com.sky.ai.agent.tool;

import com.sky.ai.agent.AiTool;
import com.sky.context.BaseContext;
import com.sky.mapper.AiMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按人数/预算/辣度做可解释的配餐。
 * 这是规则算法，不是大模型“随便挑”：价格全部来自菜单表。
 */
@Component
public class ComboTool implements AiTool {

    @Autowired
    private AiMapper aiMapper;

    @Override
    public String name() {
        return "recommendCombo";
    }

    @Override
    public String description() {
        return "按人数、预算、是否吃辣，从真实菜单里组合一套菜（荤+素+主食+饮料），保证总价不超过预算。";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("people", MenuTool.numberProp("用餐人数"));
        props.put("budget", MenuTool.numberProp("总预算，单位元"));
        props.put("spicy", MenuTool.booleanProp("true 吃辣，false 不吃辣，可为空"));
        props.put("keyword", MenuTool.stringProp("口味关键词，可为空"));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", new ArrayList<String>());
        return schema;
    }

    @Override
    public Map<String, Object> execute(Long userId, Map<String, Object> args) {
        return execute(userId, BaseContext.getStoreId(), args);
    }

    public Map<String, Object> execute(Long userId, Long storeId, Map<String, Object> args) {
        int people = 1;
        if (args.get("people") != null) {
            try {
                people = (int) Double.parseDouble(String.valueOf(args.get("people")));
            } catch (NumberFormatException ignored) {
            }
        }
        BigDecimal budget = MenuTool.decimal(args.get("budget"));
        Boolean spicy = MenuTool.bool(args.get("spicy"));
        String keyword = MenuTool.str(args.get("keyword"));
        return recommend(people, budget, spicy, keyword, storeId);
    }

    public Map<String, Object> recommend(int people, BigDecimal budget, Boolean spicy, String keyword) {
        return recommend(people, budget, spicy, keyword, BaseContext.getStoreId());
    }

    public Map<String, Object> recommend(int people, BigDecimal budget, Boolean spicy, String keyword, Long storeId) {
        return recommend(people, budget, spicy, keyword, storeId, false);
    }

    /**
     * mild=true 时额外配一份清淡蔬菜（带小孩/老人/孕妇时使用）。
     */
    public Map<String, Object> recommend(int people, BigDecimal budget, Boolean spicy, String keyword, Long storeId, boolean mild) {
        Long scopedStoreId = storeId != null ? storeId : BaseContext.getStoreId();
        List<Map<String, Object>> rows;
        if (scopedStoreId == null) {
            rows = new ArrayList<>();
        } else {
            rows = aiMapper.topDishes(100, scopedStoreId);
        }
        List<Map<String, Object>> meats = new ArrayList<>();
        List<Map<String, Object>> vegetables = new ArrayList<>();
        List<Map<String, Object>> staples = new ArrayList<>();
        List<Map<String, Object>> drinks = new ArrayList<>();

        for (Map<String, Object> row : rows) {
            String name = MenuTool.str(row.get("name"));
            String desc = MenuTool.str(row.get("description"));
            BigDecimal price = MenuTool.decimal(row.get("price"));
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            boolean hot = MenuTool.isHot(name, desc) || spicyLevelOf(row) >= 1;
            if (Boolean.FALSE.equals(spicy) && hot) {
                continue;
            }
            if (!keyword.isEmpty() && !name.contains(keyword) && !desc.contains(keyword)) {
                continue;
            }
            Map<String, Object> item = MenuTool.compactDish(row);
            item.put("quantity", 1);
            item.put("hot", hot);
            item.put("light", MenuTool.str(row.get("taste")).contains("清淡"));
            if (isStaple(name)) {
                staples.add(item);
            } else if (isDrink(name)) {
                drinks.add(item);
            } else if (isVegetable(name)) {
                vegetables.add(item);
            } else {
                meats.add(item);
            }
        }

        Comparator<Map<String, Object>> byPriceDesc = new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return MenuTool.decimal(b.get("price")).compareTo(MenuTool.decimal(a.get("price")));
            }
        };
        Comparator<Map<String, Object>> byPriceAsc = new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return MenuTool.decimal(a.get("price")).compareTo(MenuTool.decimal(b.get("price")));
            }
        };
        if (Boolean.TRUE.equals(spicy)) {
            List<Map<String, Object>> hotMeats = new ArrayList<>();
            for (Map<String, Object> item : meats) {
                if (Boolean.TRUE.equals(item.get("hot"))) {
                    hotMeats.add(item);
                }
            }
            if (!hotMeats.isEmpty()) {
                meats = hotMeats;
            }
        }
        meats.sort(byPriceDesc);
        vegetables.sort(byPriceDesc);
        staples.sort(byPriceAsc);
        drinks.sort(byPriceAsc);

        List<Map<String, Object>> chosen = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;

        // 荤菜 1 份；主食按人数；饮料按两人一份；素菜 1 份。
        // 预算不足时优先保证主食和荤菜，饮料/素菜可以不要。
        int stapleQty = Math.max(1, people);
        int drinkQty = Math.max(1, (people + 1) / 2);

        // 先保荤菜，但给主食留预算：荤菜最多占预算 55%。
        // 这样 3 人 100 元不会先拿 68 元牛排，再把主食挤成“同一种面 ×3”。
        Map<String, Object> meat = firstWithin(meats,
                budget == null ? null : budget.multiply(new BigDecimal("0.55")), 1);
        if (meat != null) {
            meat.put("quantity", 1);
            chosen.add(meat);
            total = total.add(lineTotal(meat));
        }

        Map<String, Object> staple = firstWithin(staples, remaining(budget, total), 1);
        if (staple != null) {
            int qty = quantityWithin(staple, remaining(budget, total), stapleQty);
            if (qty > 0) {
                staple.put("quantity", qty);
                chosen.add(staple);
                total = total.add(lineTotal(staple));
            }
        }

        Map<String, Object> veg = firstWithin(vegetables, remaining(budget, total), 1);
        if (veg != null) {
            veg.put("quantity", 1);
            chosen.add(veg);
            total = total.add(lineTotal(veg));
        }

        int mildAdded = 0;
        if (mild) {
            java.util.Set<String> chosenNames = new java.util.HashSet<>();
            for (Map<String, Object> item : chosen) {
                chosenNames.add(MenuTool.str(item.get("name")));
            }
            for (Map<String, Object> extra : vegetables) {
                if (mildAdded >= 2) {
                    break;
                }
                if (!Boolean.TRUE.equals(extra.get("light"))) {
                    continue;
                }
                if (chosenNames.contains(MenuTool.str(extra.get("name")))) {
                    continue;
                }
                if (firstWithin(java.util.Collections.singletonList(extra), remaining(budget, total), 1) == null) {
                    continue;
                }
                extra.put("quantity", 1);
                chosen.add(extra);
                chosenNames.add(MenuTool.str(extra.get("name")));
                total = total.add(lineTotal(extra));
                mildAdded++;
            }
        }

        Map<String, Object> drink = firstWithin(drinks, remaining(budget, total), 1);
        if (drink != null) {
            int qty = quantityWithin(drink, remaining(budget, total), drinkQty);
            if (qty > 0) {
                drink.put("quantity", qty);
                chosen.add(drink);
                total = total.add(lineTotal(drink));
            }
        }

        if (budget != null && total.compareTo(budget) > 0) {
            // 兜底：去掉最贵的非主食；仍超则减少主食份数
            removeMostExpensive(chosen, total, budget, staples);
            total = sum(chosen);
            while (budget != null && total.compareTo(budget) > 0) {
                Map<String, Object> reduce = null;
                for (Map<String, Object> item : chosen) {
                    int q = item.get("quantity") == null ? 1 : Integer.parseInt(String.valueOf(item.get("quantity")));
                    if (q > 1 && (reduce == null || MenuTool.decimal(item.get("price"))
                            .compareTo(MenuTool.decimal(reduce.get("price"))) > 0)) {
                        reduce = item;
                    }
                }
                if (reduce == null) {
                    break;
                }
                int q = Integer.parseInt(String.valueOf(reduce.get("quantity"))) - 1;
                total = total.subtract(MenuTool.decimal(reduce.get("price")));
                reduce.put("quantity", q);
            }
        }

        for (Map<String, Object> item : chosen) {
            item.putIfAbsent("storeId", scopedStoreId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", chosen);
        result.put("total", total.setScale(2, RoundingMode.HALF_UP));
        result.put("people", people);
        result.put("budget", budget == null ? BigDecimal.ZERO : budget);
        result.put("remaining", budget == null ? BigDecimal.ZERO
                : budget.subtract(total).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP));
        Map<String, Object> confirm = new LinkedHashMap<>();
        confirm.put("type", "combo");
        confirm.put("storeId", scopedStoreId);
        confirm.put("items", chosen);
        confirm.put("total", total.setScale(2, RoundingMode.HALF_UP));
        result.put("confirm", confirm);
        result.put("answer", answer(people, budget, spicy, chosen, total, mild, mildAdded));
        result.put("mildAdded", mildAdded);
        return result;
    }

    /**
     * 只有人数和“清淡”口味、没有预算时，不调用模型自由发挥；
     * 直接从当前门店选 2 道清淡素菜，避免推荐扣肉、油炸或辣菜。
     */
    public Map<String, Object> recommendLight(int people, Long storeId) {
        Long scopedStoreId = storeId != null ? storeId : BaseContext.getStoreId();
        List<Map<String, Object>> rows = scopedStoreId == null
                ? new ArrayList<>() : aiMapper.topDishes(100, scopedStoreId);
        List<Map<String, Object>> light = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String name = MenuTool.str(row.get("name"));
            String desc = MenuTool.str(row.get("description"));
            BigDecimal price = MenuTool.decimal(row.get("price"));
            if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) continue;
            if (MenuTool.isHot(name, desc) || spicyLevelOf(row) >= 1) continue;
            if (!isVegetable(name)) continue;
            String taste = MenuTool.str(row.get("taste"));
            if (!taste.contains("清淡")) continue;
            Map<String, Object> item = MenuTool.compactDish(row);
            item.put("quantity", 1);
            item.put("storeId", scopedStoreId);
            item.put("light", true);
            light.add(item);
        }
        light.sort(new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return MenuTool.decimal(a.get("price")).compareTo(MenuTool.decimal(b.get("price")));
            }
        });
        List<Map<String, Object>> chosen = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < light.size() && i < 2; i++) {
            Map<String, Object> item = light.get(i);
            chosen.add(item);
            total = total.add(lineTotal(item));
        }
        StringBuilder sb = new StringBuilder();
        sb.append("\u6309 ").append(people).append(" \u4eba\u3001\u6e05\u6de1\u4e0d\u8fa3\uff0c\u7ed9\u4f60\u63a8\u8350\uff1a");
        for (int i = 0; i < chosen.size(); i++) {
            if (i > 0) sb.append("\uff1b");
            sb.append(MenuTool.str(chosen.get(i).get("name"))).append(" \u00a5").append(chosen.get(i).get("price"));
        }
        sb.append("\u3002\u5408\u8ba1 \u00a5").append(total.setScale(2, RoundingMode.HALF_UP))
                .append("\uff0c\u786e\u8ba4\u540e\u53ef\u52a0\u5165\u8d2d\u7269\u8f66\u3002");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", chosen);
        result.put("total", total.setScale(2, RoundingMode.HALF_UP));
        result.put("people", people);
        result.put("budget", BigDecimal.ZERO);
        result.put("remaining", BigDecimal.ZERO);
        result.put("answer", sb.toString());
        return result;
    }

    private Map<String, Object> firstWithin(List<Map<String, Object>> list, BigDecimal cap, int quantity) {
        for (Map<String, Object> item : list) {
            BigDecimal line = lineTotal(item).multiply(new BigDecimal(quantity));
            if (cap == null || line.compareTo(cap) <= 0) {
                return item;
            }
        }
        return null;
    }

    private int quantityWithin(Map<String, Object> item, BigDecimal cap, int wanted) {
        if (cap == null) {
            return Math.max(1, wanted);
        }
        BigDecimal price = MenuTool.decimal(item.get("price"));
        if (price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            return 0;
        }
        int qty = wanted;
        while (qty > 0 && price.multiply(new BigDecimal(qty)).compareTo(cap) > 0) {
            qty--;
        }
        return Math.max(0, qty);
    }

    private BigDecimal lineTotal(Map<String, Object> item) {
        int quantity = item.get("quantity") == null ? 1 : Integer.parseInt(String.valueOf(item.get("quantity")));
        return MenuTool.decimal(item.get("price")).multiply(new BigDecimal(quantity));
    }

    private BigDecimal remaining(BigDecimal budget, BigDecimal total) {
        if (budget == null) {
            return null;
        }
        return budget.subtract(total).max(BigDecimal.ZERO);
    }

    private void removeMostExpensive(List<Map<String, Object>> chosen, BigDecimal total,
                                     BigDecimal budget, List<Map<String, Object>> staples) {
        while (total.compareTo(budget) > 0 && chosen.size() > 1) {
            Map<String, Object> max = null;
            for (Map<String, Object> item : chosen) {
                if (isStaple(MenuTool.str(item.get("name")))) {
                    continue;
                }
                if (max == null || MenuTool.decimal(item.get("price"))
                        .compareTo(MenuTool.decimal(max.get("price"))) > 0) {
                    max = item;
                }
            }
            if (max == null) {
                break;
            }
            chosen.remove(max);
            total = total.subtract(lineTotal(max));
        }
    }

    private BigDecimal sum(List<Map<String, Object>> chosen) {
        BigDecimal total = BigDecimal.ZERO;
        for (Map<String, Object> item : chosen) {
            total = total.add(lineTotal(item));
        }
        return total;
    }

    private static int spicyLevelOf(Map<String, Object> row) {
        Object value = row.get("spicyLevel");
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }

    private String answer(int people, BigDecimal budget, Boolean spicy,
                          List<Map<String, Object>> chosen, BigDecimal total, boolean mild, int mildAdded) {
        StringBuilder sb = new StringBuilder();
        sb.append("按 ").append(people).append(" 人");
        if (budget != null && budget.compareTo(BigDecimal.ZERO) > 0) {
            sb.append("、预算 ¥").append(budget.setScale(0, RoundingMode.HALF_UP));
        }
        if (Boolean.TRUE.equals(spicy)) {
            sb.append("、吃辣");
        } else if (Boolean.FALSE.equals(spicy)) {
            sb.append("、不吃辣");
        }
        sb.append("，给你配了：");
        for (int i = 0; i < chosen.size(); i++) {
            if (i > 0) {
                sb.append("；");
            }
            Map<String, Object> item = chosen.get(i);
            int quantity = item.get("quantity") == null ? 1 : Integer.parseInt(String.valueOf(item.get("quantity")));
            sb.append(item.get("name"));
            if (quantity > 1) {
                sb.append(" ×").append(quantity);
            }
            sb.append(" ¥").append(lineTotal(item));
        }
        sb.append("。合计 ¥").append(total.setScale(2, RoundingMode.HALF_UP));
        if (budget != null && budget.compareTo(BigDecimal.ZERO) > 0) {
            sb.append("，预算还剩 ¥")
                    .append(budget.subtract(total).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP));
        }
        if (mildAdded > 0) {
            sb.append("；已按带小孩/老人另外配了 ").append(mildAdded).append(" 份清淡蔬菜");
        } else if (mild) {
            sb.append("；菜单里暂时没有剩余预算内的清淡蔬菜，建议单点一份清炒小油菜");
        }
        sb.append("。确认的话点“加入购物车”。");
        return sb.toString();
    }

    private boolean isStaple(String name) {
        return name.contains("米饭") || name.contains("馒头") || name.contains("面")
                || name.contains("粉") || name.contains("粥") || name.contains("饺");
    }

    private boolean isDrink(String name) {
        return name.contains("饮") || name.contains("汁") || name.contains("茶")
                || name.contains("可乐") || name.contains("雪碧") || name.contains("汤");
    }

    private boolean isVegetable(String name) {
        return name.contains("蔬") || name.contains("菜") || name.contains("瓜")
                || name.contains("豆腐") || name.contains("藕") || name.contains("土豆")
                || name.contains("茄") || name.contains("蛋");
    }
}
