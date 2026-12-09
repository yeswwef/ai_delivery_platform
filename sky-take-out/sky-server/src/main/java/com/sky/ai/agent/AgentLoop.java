package com.sky.ai.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.LlmResponse;
import com.sky.entity.AiMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手写 tool loop：模型可以查菜单/购物车/订单/配餐，最多 3 轮。
 * 不引入 Spring AI / LangGraph，2C2G 下足够可控。
 */
@Slf4j
@Component
public class AgentLoop {

    private static final int MAX_ROUNDS = 3;
    private static final int MAX_HISTORY = 6;

    @Autowired
    private LlmClient llmClient;
    @Autowired
    private ToolRegistry toolRegistry;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public Result run(Long userId, String message, List<AiMessage> history) {
        if (!llmClient.enabled()) {
            return null;
        }
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(role("system", systemPrompt()));
        if (history != null) {
            int from = Math.max(0, history.size() - MAX_HISTORY);
            for (int i = from; i < history.size(); i++) {
                AiMessage item = history.get(i);
                if ("user".equals(item.getRole()) || "assistant".equals(item.getRole())) {
                    messages.add(role(item.getRole(), item.getContent()));
                }
            }
        }
        messages.add(role("user", message));

        List<Map<String, Object>> traces = new ArrayList<>();
        List<Map<String, Object>> products = new ArrayList<>();

        for (int round = 0; round < MAX_ROUNDS; round++) {
            LlmResponse resp = llmClient.chatWithTools(messages, toolRegistry.schemas());
            if (resp == null) {
                return null;
            }
            if (!resp.hasToolCalls()) {
                String content = resp.getContent();
                if (content == null || content.trim().isEmpty()) {
                    return null;
                }
                return new Result(content.trim(), products, traces);
            }

            // assistant 的 tool_calls 必须原样回填，否则模型下一轮不认
            Map<String, Object> assistant = new LinkedHashMap<>();
            assistant.put("role", "assistant");
            assistant.put("content", resp.getContent() == null ? "" : resp.getContent());
            List<Map<String, Object>> calls = new ArrayList<>();
            for (LlmResponse.ToolCall call : resp.getToolCalls()) {
                Map<String, Object> function = new LinkedHashMap<>();
                function.put("name", call.getName());
                function.put("arguments", call.getArguments());
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", call.getId());
                item.put("type", "function");
                item.put("function", function);
                calls.add(item);
            }
            assistant.put("tool_calls", calls);
            messages.add(assistant);

            for (LlmResponse.ToolCall call : resp.getToolCalls()) {
                long start = System.currentTimeMillis();
                Map<String, Object> args = parseArgs(call.getArguments());
                Map<String, Object> trace = new LinkedHashMap<>();
                trace.put("name", call.getName());
                trace.put("args", args);
                String status = "SUCCESS";
                Map<String, Object> result;
                try {
                    result = toolRegistry.execute(userId, call.getName(), args);
                    collectProducts(result, products);
                } catch (Exception e) {
                    status = "FAIL";
                    result = new LinkedHashMap<>();
                    result.put("error", e.getMessage() == null ? "工具执行失败" : e.getMessage());
                    log.warn("AI tool {} failed: {}", call.getName(), e.getMessage());
                }
                long cost = System.currentTimeMillis() - start;
                trace.put("result", result);
                trace.put("status", status);
                trace.put("latencyMs", cost);
                traces.add(trace);

                messages.add(toolMessage(call.getId(), result));
            }
        }

        // 超过轮数仍没有最终回答：不让模型继续死循环
        return new Result("我需要再确认一下。你可以换个说法，或者让我帮你转人工。", products, traces);
    }

    private Map<String, Object> role(String role, String content) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("role", role);
        map.put("content", content == null ? "" : content);
        return map;
    }

    private Map<String, Object> toolMessage(String toolCallId, Map<String, Object> result) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("role", "tool");
        map.put("tool_call_id", toolCallId);
        map.put("content", toJson(result));
        return map;
    }

    @SuppressWarnings("unchecked")
    private void collectProducts(Map<String, Object> result, List<Map<String, Object>> products) {
        Object items = result.get("items");
        if (items instanceof List) {
            for (Object item : (List<Object>) items) {
                if (item instanceof Map) {
                    Map<String, Object> product = new LinkedHashMap<>((Map<String, Object>) item);
                    product.putIfAbsent("type", "dish");
                    products.add(product);
                }
            }
        }
    }

    private Map<String, Object> parseArgs(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("tool args parse failed: {}", json);
            return new LinkedHashMap<>();
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String systemPrompt() {
        return "你是真香外卖的 AI 管家，负责点餐、查订单、售后。"
                + "所有菜名、价格、库存、购物车、订单状态必须通过工具查询，禁止编造。"
                + "用户问人数/预算/口味时优先调用 recommendCombo；问具体菜时调用 searchMenu；"
                + "问购物车调用 getCart；问订单调用 getLatestOrder。"
                + "工具没有返回的内容不要猜。写操作（加购/下单）必须让用户确认，不能直接执行。"
                + "回答中文、简洁，150 字以内，不要输出 Markdown 表格。"
                + "如果问题超出点餐/订单/售后范围，直接说你能做什么，不要硬推荐菜。";
    }

    public static class Result {
        private final String answer;
        private final List<Map<String, Object>> products;
        private final List<Map<String, Object>> traces;

        public Result(String answer, List<Map<String, Object>> products, List<Map<String, Object>> traces) {
            this.answer = answer;
            this.products = products;
            this.traces = traces;
        }

        public String getAnswer() {
            return answer;
        }

        public List<Map<String, Object>> getProducts() {
            return products;
        }

        public List<Map<String, Object>> getTraces() {
            return traces;
        }
    }
}
