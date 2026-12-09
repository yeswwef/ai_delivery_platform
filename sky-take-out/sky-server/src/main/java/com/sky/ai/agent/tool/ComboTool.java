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
        return recommend(people, budget, spicy, keyword);
    }

    public Map<String, Object> recommend(int people, BigDecimal budget, Boolean spicy, String keyword) {
        List<Map<String, Object>> rows = aiMapper.topDishes(100, BaseContext.getStoreId());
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
            boolean hot = MenuTool.isHot(name, desc);
            if (Boolean.FALSE.equals(spicy) && hot) {
                continue;
            }
            if (!keyword.isEmpty() && !name.contains(keyword) && !desc.contains(keyword)) {
                continue;
            }
            Map<String, Object> item = MenuTool.compactDish(row);
            item.put("quantity", 1);
            item.put("hot", hot);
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

        Map<String, Object> meat = firstWithin(meats,
                budget == null ? null : budget.multiply(new BigDecimal("0.70")), 1);
        if (meat == null && !meats.isEmpty()) {
            meat = meats.get(meats.size() - 1);
        }
        if (meat != null) {
            meat.put("quantity", 1);
            chosen.add(meat);
            total = total.add(lineTotal(meat));
        }

        Map<String, Object> staple = firstWithin(staples, remaining(budget, total), stapleQty);
        if (staple == null && !staples.isEmpty()) {
            staple = staples.get(0);
        }
        if (staple != null) {
            staple.put("quantity", stapleQty);
            chosen.add(staple);
            total = total.add(lineTotal(staple));
        }

        Map<String, Object> veg = firstWithin(vegetables, remaining(budget, total), 1);
        if (veg != null) {
            veg.put("quantity", 1);
            chosen.add(veg);
            total = total.add(lineTotal(veg));
        }

        Map<String, Object> drink = firstWithin(drinks, remaining(budget, total), drinkQty);
        if (drink != null) {
            drink.put("quantity", drinkQty);
            chosen.add(drink);
            total = total.add(lineTotal(drink));
        }

        if (budget != null && total.compareTo(budget) > 0) {
            // 超预算时先去掉最贵的非主食，再重新计算
            removeMostExpensive(chosen, total, budget, staples);
            total = sum(chosen);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", chosen);
        result.put("total", total.setScale(2, RoundingMode.HALF_UP));
        result.put("people", people);
        result.put("budget", budget == null ? BigDecimal.ZERO : budget);
        result.put("remaining", budget == null ? BigDecimal.ZERO
                : budget.subtract(total).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP));
        result.put("answer", answer(people, budget, spicy, chosen, total));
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

    private String answer(int people, BigDecimal budget, Boolean spicy,
                          List<Map<String, Object>> chosen, BigDecimal total) {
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
