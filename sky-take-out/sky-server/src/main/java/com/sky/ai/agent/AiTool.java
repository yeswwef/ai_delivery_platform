package com.sky.ai.agent;

import java.util.Map;

/**
 * AI 可调用的工具。实现类由 Spring 注入到 ToolRegistry。
 */
public interface AiTool {

    String name();

    String description();

    /**
     * OpenAI function calling 的 parameters JSON Schema。
     */
    Map<String, Object> parameters();

    /**
     * 执行工具。返回值必须可 JSON 序列化，且只能来自数据库/缓存。
     */
    Map<String, Object> execute(Long userId, Map<String, Object> args) throws Exception;
}
