package com.sky.ai.agent.tool;

import com.sky.ai.agent.AiTool;
import com.sky.mapper.AiMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class OrderTool implements AiTool {

    @Autowired
    private AiMapper aiMapper;

    @Override
    public String name() {
        return "getLatestOrder";
    }

    @Override
    public String description() {
        return "查询当前用户最近一笔订单的订单号、状态、金额和下单时间。";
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
        Map<String, Object> order = aiMapper.latestOrder(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("order", order);
        result.put("found", order != null);
        return result;
    }
}
