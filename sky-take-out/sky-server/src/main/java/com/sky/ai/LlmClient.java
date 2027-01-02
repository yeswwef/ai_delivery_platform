package com.sky.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek OpenAI 兼容接口的最小封装。
 * 没配置 DEEPSEEK_API_KEY 时返回 null，业务走本地模板。
 */
@Slf4j
@Component
public class LlmClient {

    @Value("${sky.ai.api-key:}")
    private String apiKey;

    @Value("${sky.ai.base-url:https://api.deepseek.com}")
    private String baseUrl;

    @Value("${sky.ai.model:deepseek-chat}")
    private String model;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private ChatModel chatModel;

    private Map<String, String> message(String role, String content) {
        Map<String, String> map = new HashMap<>();
        map.put("role", role);
        map.put("content", content);
        return map;
    }

    public boolean enabled() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    /**
     * 返回是否配置了可用的真实 Key；占位值不算可用，避免元问题/降级话术误导。
     */
    public boolean isRealKeyConfigured() {
        if (!enabled()) {
            return false;
        }
        String key = apiKey.trim().toLowerCase();
        return !key.contains("placeholder")
                && !key.contains("your-")
                && !key.startsWith("sk-xxx");
    }

    public LlmResponse chatWithTools(List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
        if (!enabled()) {
            return null;
        }
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000);
            factory.setReadTimeout(20000);
            RestTemplate restTemplate = new RestTemplate(factory);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey.trim());

            Map<String, Object> body = new HashMap<>();
            body.put("model", model);
            body.put("messages", messages);
            body.put("temperature", 0.3);
            body.put("max_tokens", 800);
            body.put("stream", false);
            if (tools != null && !tools.isEmpty()) {
                body.put("tools", tools);
                body.put("tool_choice", "auto");
            }

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            String response = restTemplate.postForObject(baseUrl + "/chat/completions", request, String.class);
            if (response == null) {
                return null;
            }
            JsonNode root = objectMapper.readTree(response);
            JsonNode choice = root.path("choices").path(0);
            JsonNode message = choice.path("message");
            String content = message.path("content").isMissingNode()
                    ? null : message.path("content").asText(null);

            List<LlmResponse.ToolCall> calls = new ArrayList<>();
            JsonNode toolCalls = message.path("tool_calls");
            if (toolCalls.isArray()) {
                for (JsonNode call : toolCalls) {
                    JsonNode function = call.path("function");
                    calls.add(LlmResponse.ToolCall.builder()
                            .id(call.path("id").asText())
                            .name(function.path("name").asText())
                            .arguments(function.path("arguments").asText("{}"))
                            .build());
                }
            }

            JsonNode usage = root.path("usage");
            return LlmResponse.builder()
                    .content(content)
                    .toolCalls(calls)
                    .promptTokens(usage.path("prompt_tokens").isMissingNode() ? null : usage.path("prompt_tokens").asInt())
                    .completionTokens(usage.path("completion_tokens").isMissingNode() ? null : usage.path("completion_tokens").asInt())
                    .build();
        } catch (Exception e) {
            log.warn("LLM tool 调用失败，回退: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 多轮消息对话（OpenAI 兼容 chat/completions）。
     * messages 每项包含 role(system/user/assistant) 与 content；失败或未配置 Key 时返回 null。
     */
    public String chatMessages(List<Map<String, String>> messages) {
        if (!enabled() || messages == null || messages.isEmpty()) {
            return null;
        }
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(4000);
            factory.setReadTimeout(30000);
            RestTemplate restTemplate = new RestTemplate(factory);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey.trim());

            Map<String, Object> body = new HashMap<>();
            body.put("model", model);
            body.put("messages", messages);
            body.put("temperature", 0.35);
            body.put("max_tokens", 800);
            body.put("stream", false);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            String response = restTemplate.postForObject(baseUrl + "/chat/completions", request, String.class);
            if (response == null) {
                return null;
            }
            JsonNode root = objectMapper.readTree(response);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            return content.isMissingNode() || content.asText().trim().isEmpty() ? null : content.asText().trim();
        } catch (Exception e) {
            log.warn("LLM 多轮对话调用失败: {}", e.getMessage());
            return null;
        }
    }

    public String chat(String systemPrompt, String userPrompt) {
        if (!enabled()) {
            return null;
        }
        // Spring AI 路径：ChatModel 由 spring-ai-starter-model-openai 自动装配
        if (chatModel != null) {
            try {
                String content = ChatClient.create(chatModel)
                        .prompt()
                        .system(systemPrompt)
                        .user(userPrompt)
                        .call()
                        .content();
                if (content != null && !content.trim().isEmpty()) {
                    log.info("Spring AI ChatModel 调用成功，contentLength={}", content.length());
                    return content.trim();
                }
            } catch (Exception e) {
                log.warn("Spring AI ChatModel 调用失败，回退 HTTP: {}", e.getMessage());
            }
        }
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(4000);
            factory.setReadTimeout(20000);
            RestTemplate restTemplate = new RestTemplate(factory);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey.trim());

            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(message("system", systemPrompt));
            messages.add(message("user", userPrompt));

            Map<String, Object> body = new HashMap<>();
            body.put("model", model);
            body.put("messages", messages);
            body.put("temperature", 0.3);
            body.put("max_tokens", 600);
            body.put("stream", false);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            String response = restTemplate.postForObject(baseUrl + "/chat/completions", request, String.class);
            if (response == null) {
                return null;
            }
            JsonNode root = objectMapper.readTree(response);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            return content.isMissingNode() || content.asText().trim().isEmpty() ? null : content.asText().trim();
        } catch (Exception e) {
            log.warn("LLM 调用失败，回退本地模板: {}", e.getMessage());
            return null;
        }
    }
}
