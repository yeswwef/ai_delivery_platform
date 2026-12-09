package com.sky.ai;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次大模型调用的结果，兼容 OpenAI / DeepSeek 的 tool_calls 返回。
 */
@Data
@Builder
public class LlmResponse {

    private String content;
    private List<ToolCall> toolCalls;
    private Integer promptTokens;
    private Integer completionTokens;

    @Data
    @Builder
    public static class ToolCall {
        private String id;
        private String name;
        private String arguments;
    }

    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }

    public static LlmResponse text(String content, Integer promptTokens, Integer completionTokens) {
        return LlmResponse.builder()
                .content(content)
                .toolCalls(new ArrayList<>())
                .promptTokens(promptTokens)
                .completionTokens(completionTokens)
                .build();
    }
}
