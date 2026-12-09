package com.sky.ai.agent;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具白名单。模型只能调用这里注册过的工具。
 */
@Slf4j
@Component
public class ToolRegistry {

    private final Map<String, AiTool> tools = new LinkedHashMap<>();

    @Autowired
    public ToolRegistry(List<AiTool> toolList) {
        if (toolList != null) {
            for (AiTool tool : toolList) {
                tools.put(tool.name(), tool);
            }
        }
        log.info("AI tools registered: {}", tools.keySet());
    }

    public AiTool get(String name) {
        return tools.get(name);
    }

    /**
     * 转成 OpenAI / DeepSeek 的 tools 数组。
     */
    public List<Map<String, Object>> schemas() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (AiTool tool : tools.values()) {
            Map<String, Object> function = new LinkedHashMap<>();
            function.put("name", tool.name());
            function.put("description", tool.description());
            function.put("parameters", tool.parameters());

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", "function");
            item.put("function", function);
            list.add(item);
        }
        return list;
    }

    public Map<String, Object> execute(Long userId, String name, Map<String, Object> args) throws Exception {
        AiTool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("未授权的工具: " + name);
        }
        Map<String, Object> safeArgs = args == null ? new HashMap<String, Object>() : args;
        return tool.execute(userId, safeArgs);
    }
}
