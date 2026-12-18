package com.sky.ai.agent.tool;

import com.sky.ai.agent.AiTool;
import com.sky.context.BaseContext;
import com.sky.mapper.AiMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按关键词/价格/辣度查真实菜品。价格与库存以数据库为准。
 */
@Component
public class MenuTool implements AiTool {

    @Autowired
    private AiMapper aiMapper;

    @Override
    public String name() {
        return "searchMenu";
    }

    @Override
    public String description() {
        return "按关键词、最高价格、是否吃辣查询在售菜品，返回真实菜名、价格、图片和描述。";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("keyword", stringProp("菜名或口味关键词，可为空"));
        props.put("maxPrice", numberProp("最高单价，可为空"));
        props.put("spicy", booleanProp("true 表示想吃辣，false 表示不吃辣，可为空"));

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

    /**
     * storeId 由 ToolContext 显式传入；为 null 时绝不退化成全库查询。
     */
    public Map<String, Object> execute(Long userId, Long storeId, Map<String, Object> args) {
        Long scopedStoreId = storeId != null ? storeId : BaseContext.getStoreId();
        if (scopedStoreId == null) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("items", new ArrayList<>());
            empty.put("count", 0);
            empty.put("hint", "当前门店上下文缺失，请先选择门店");
            return empty;
        }
        String keyword = str(args.get("keyword"));
        if (keyword.contains("台江") || keyword.contains("金山") || keyword.contains("仓山") || keyword.contains("本店") || keyword.contains("这家店")) { keyword = ""; }
        keyword = keyword.replace("帮我", "").replace("请问", "").replace("麻烦", "")
                .replace("推荐", "").replace("有什么", "").replace("有哪些", "")
                .replace("吗", "").replace("？", "").replace("?", "").trim();
        if (keyword.contains("招牌") || keyword.contains("热销") || keyword.contains("人气") || keyword.contains("特色")) {
            keyword = "";
        }
        BigDecimal maxPrice = decimal(args.get("maxPrice"));
        Boolean spicy = bool(args.get("spicy"));

        List<Map<String, Object>> rows = aiMapper.topDishes(100, scopedStoreId);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String name = str(row.get("name"));
            String desc = str(row.get("description"));
            BigDecimal price = decimal(row.get("price"));
            if (maxPrice != null && price.compareTo(maxPrice) > 0) {
                continue;
            }
            if (keyword != null && !keyword.isEmpty()
                    && !name.contains(keyword) && !desc.contains(keyword)
                    && !(keyword.length() >= 2 && (name.contains(keyword.substring(0, 2))
                    || desc.contains(keyword.substring(0, 2))))) {
                continue;
            }
            boolean hot = isHot(name, desc);
            if (Boolean.TRUE.equals(spicy) && !hot) {
                continue;
            }
            if (Boolean.FALSE.equals(spicy) && hot) {
                continue;
            }
            items.add(compactDish(row));
            if (items.size() >= 5) {
                break;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("count", items.size());
        result.put("hint", "只展示前 5 道真实在售菜品；需要更多再说明条件");
        result.put("note", "只返回数据库在售菜品，禁止编造价格");
        return result;
    }

    /**
     * 工具结果只保留模型和前端卡片需要的字段，避免整行数据把上下文撑大。
     */
    public static Map<String, Object> compactDish(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.get("id"));
        item.put("storeId", row.get("storeId"));
        item.put("name", row.get("name"));
        item.put("price", row.get("price"));
        item.put("image", row.get("image"));
        item.put("description", row.get("description"));
        item.put("type", "dish");
        return item;
    }

    static boolean isHot(String name, String desc) {
        String text = (name == null ? "" : name) + (desc == null ? "" : desc);
        return text.contains("辣") || text.contains("椒") || text.contains("麻")
                || text.contains("牛蛙") || text.contains("香锅") || text.contains("馋嘴")
                || text.contains("水煮") || text.contains("剁椒") || text.contains("毛血旺");
    }

    static Map<String, Object> stringProp(String desc) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "string");
        p.put("description", desc);
        return p;
    }

    static Map<String, Object> numberProp(String desc) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "number");
        p.put("description", desc);
        return p;
    }

    static Map<String, Object> booleanProp(String desc) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", "boolean");
        p.put("description", desc);
        return p;
    }

    static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    static BigDecimal decimal(Object value) {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    static Boolean bool(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }
}
