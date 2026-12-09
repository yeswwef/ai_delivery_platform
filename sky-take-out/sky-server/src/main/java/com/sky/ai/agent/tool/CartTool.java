package com.sky.ai.agent.tool;

import com.sky.ai.agent.AiTool;
import com.sky.mapper.AiMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class CartTool implements AiTool {

    @Autowired
    private AiMapper aiMapper;

    @Override
    public String name() {
        return "getCart";
    }

    @Override
    public String description() {
        return "查询当前用户购物车中的商品、数量和金额。";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", new LinkedHashMap<String, Object>());
        schema.put("required", new ArrayList<String>());
        return schema;
    }

    @Override
    public Map<String, Object> execute(Long userId, Map<String, Object> args) {
        List<Map<String, Object>> items = aiMapper.cartItems(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items == null ? new ArrayList<>() : items);
        result.put("count", items == null ? 0 : items.size());
        return result;
    }
}
