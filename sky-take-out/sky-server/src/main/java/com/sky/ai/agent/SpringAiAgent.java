package com.sky.ai.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import com.sky.ai.workflow.WorkflowToolGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Spring AI 版的 Agent 循环。
 * 不再手写 tool_calls 轮询：由 ChatClient 调模型，模型选择工具，
 * Spring AI 执行并回填，最多由框架完成内部循环。
 */
@Slf4j
@Component
public class SpringAiAgent {

    @Autowired(required = false)
    private ChatModel chatModel;

    @Autowired
    private SpringAiTools tools;

    @Autowired(required = false)
    private WorkflowToolGuard workflowToolGuard;

    /**
     * 会话记忆交给 Spring AI：同一 conversationId 自动带上最近 10 条消息。
     * 注意：当前使用内存仓库，重启后由 ai_message 展示历史，模型上下文会重新开始。
     */
    private final ChatMemory chatMemory;

    public SpringAiAgent(ChatMemory chatMemory) {
        this.chatMemory = chatMemory;
    }

    public Result run(Long userId, Long conversationId, String message) {
        return run(userId, com.sky.context.BaseContext.getStoreId(), conversationId, message);
    }

    /**
     * 显式传 storeId：工具线程/工作流线程不依赖 BaseContext ThreadLocal。
     */
    public Result run(Long userId, Long storeId, Long conversationId, String message) {
        return runWithPrompt(userId, storeId, conversationId, systemPrompt(), message);
    }

    /**
     * 多智能体协作用：同一个模型/工具，但用专家自己的 system prompt。
     */
    public Result runWithPrompt(Long userId, Long conversationId, String systemPrompt, String message) {
        return runWithPrompt(userId, com.sky.context.BaseContext.getStoreId(), conversationId, systemPrompt, message);
    }

    public Result runWithPrompt(Long userId, Long storeId, Long conversationId, String systemPrompt, String message) {
        if (chatModel == null) {
            return null;
        }
        SpringAiTools.reset();
        try {
            String answer = ChatClient.create(chatModel)
                    .prompt()
                    .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                    .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID,
                            conversationId == null ? 0L : conversationId))
                    .system(systemPrompt)
                    .user(message)
                    .tools(tools)
                    .toolContext(toolContext(userId, storeId))
                    .call()
                    .content();

            SpringAiTools.Collected collected = SpringAiTools.collected();
            log.info("SpringAiAgent answerLength={}, tools={}", answer == null ? 0 : answer.length(), collected.traces.size());
            if (answer == null || answer.trim().isEmpty()) {
                return null;
            }
            return new Result(answer, collected.products, collected.traces, collected.cart, collected.order);
        } catch (Exception e) {
            // 失败时让上层回退到原来的手写 AgentLoop/本地模板
            return null;
        } finally {
            SpringAiTools.clear();
        }
    }

    /**
     * Phase 2：按工作流角色执行专家调用。角色只拿自己的白名单工具；
     * audit 模式仍暴露全部工具并让 WorkflowToolGuard 记录越权日志，enforce 模式才真正收窄 ToolCallback 集合。
     */
    public Result runWithPromptForRole(Long userId, Long storeId, Long conversationId, String role,
                                       String systemPrompt, String message) {
        return runWithPrompt(userId, storeId, conversationId, role, systemPrompt, message, callbacksForRole(role));
    }

    /**
     * 按角色传入 ToolCallback 集合的重载；保留原 5 参数 runWithPrompt 签名不变。
     */
    public Result runWithPrompt(Long userId, Long storeId, Long conversationId, String role,
                                String systemPrompt, String message, List<ToolCallback> callbacks) {
        if (chatModel == null) {
            return null;
        }
        SpringAiTools.reset();
        try {
            String answer = ChatClient.create(chatModel)
                    .prompt()
                    .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                    .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID,
                            conversationId == null ? 0L : conversationId))
                    .system(systemPrompt)
                    .user(message)
                    .toolCallbacks(callbacks == null ? List.of() : callbacks)
                    .toolContext(toolContext(userId, storeId, null, role))
                    .call()
                    .content();

            SpringAiTools.Collected collected = SpringAiTools.collected();
            log.info("SpringAiAgent role={} answerLength={}, tools={}", role,
                    answer == null ? 0 : answer.length(), collected.traces.size());
            if (answer == null || answer.trim().isEmpty()) {
                return null;
            }
            return new Result(answer, collected.products, collected.traces, collected.cart, collected.order);
        } catch (Exception e) {
            log.warn("SpringAiAgent role={} tool-call failed: {}", role, e.getMessage());
            return null;
        } finally {
            SpringAiTools.clear();
        }
    }

    private List<ToolCallback> callbacksForRole(String role) {
        ToolCallback[] all = ToolCallbacks.from(tools);
        if (workflowToolGuard == null || !workflowToolGuard.isEnforce()) {
            return Arrays.asList(all);
        }
        Set<String> allowed = workflowToolGuard.toolsForRole(role);
        List<ToolCallback> filtered = new ArrayList<>();
        for (ToolCallback callback : all) {
            if (allowed.contains(callback.getToolDefinition().name())) {
                filtered.add(callback);
            }
        }
        return filtered;
    }

    /**
     * 真流式：由 Spring AI 直接返回 token 流。
     * 工具调用是否在流式模式下执行取决于模型/框架；调用方需要处理空流回退。
     */
    public Flux<String> stream(Long userId, Long conversationId, String message) {
        return stream(userId, com.sky.context.BaseContext.getStoreId(), conversationId, message,
                SpringAiTools.collected());
    }

    public Flux<String> stream(Long userId, Long conversationId, String message,
                               SpringAiTools.Collected collected) {
        return stream(userId, com.sky.context.BaseContext.getStoreId(), conversationId, message, collected);
    }

    /**
     * SSE 线程没有 BaseContext（ThreadLocal），storeId 必须由调用方显式传入，
     * 否则 MenuTool/OrderTool 会拿到空门店，回答成“请先选择门店”。
     */
    public Flux<String> stream(Long userId, Long storeId, Long conversationId, String message,
                               SpringAiTools.Collected collected) {
        if (chatModel == null) {
            return Flux.empty();
        }
        return ChatClient.create(chatModel)
                .prompt()
                .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .advisors(spec -> spec.param(ChatMemory.CONVERSATION_ID,
                        conversationId == null ? 0L : conversationId))
                .system(systemPrompt())
                .user(message)
                .tools(tools)
                .toolContext(toolContext(userId, storeId, collected))
                .stream()
                .content()
                .doOnComplete(() -> log.info("SpringAiAgent stream done, storeId={}, tools={}",
                        storeId, collected.traces.size()));
    }

    private Map<String, Object> toolContext(Long userId, Long storeId) {
        return toolContext(userId, storeId, null, null);
    }

    private Map<String, Object> toolContext(Long userId, Long storeId, SpringAiTools.Collected collected) {
        return toolContext(userId, storeId, collected, null);
    }

    private Map<String, Object> toolContext(Long userId, Long storeId, SpringAiTools.Collected collected, String role) {
        Map<String, Object> context = new java.util.LinkedHashMap<>();
        context.put("userId", userId == null ? 0L : userId);
        if (storeId != null) {
            context.put("storeId", storeId);
        }
        if (collected != null) {
            context.put("collector", collected);
        }
        if (role != null && !role.trim().isEmpty()) {
            context.put("role", role.trim().toUpperCase(Locale.ROOT));
        }
        return context;
    }

    private String systemPrompt() {
        return "你是真香外卖的 AI 管家，语气简洁、友好。"
                + "需要菜单、购物车、订单信息时必须调用提供的工具，不能凭记忆编造。"
                + "价格、库存、订单状态以工具返回为准。"
                + "下单、取消、退款等写操作不直接执行，只引导用户在前端确认。"
                + "被问到你是谁、什么模型、叫什么时，直接回答你是真香外卖的 AI 管家，基于 DeepSeek 大模型，不要说“不方便透露”。"
                + "如果问题与外卖无关，可以简短回答，但不要编造订单或价格。";
    }

    private String buildUserMessage(String message, List<Map<String, Object>> history) {
        if (history == null || history.isEmpty()) {
            return message;
        }
        StringBuilder sb = new StringBuilder("最近对话：\n");
        int start = Math.max(0, history.size() - 6);
        for (int i = start; i < history.size(); i++) {
            Map<String, Object> item = history.get(i);
            sb.append(item.get("role")).append(": ").append(item.get("content")).append('\n');
        }
        sb.append("\n当前问题：").append(message);
        return sb.toString();
    }

    public static class Result {
        private final String answer;
        private final List<Map<String, Object>> products;
        private final List<Map<String, Object>> traces;
        private final Map<String, Object> cart;
        private final Map<String, Object> order;

        public Result(String answer, List<Map<String, Object>> products,
                      List<Map<String, Object>> traces,
                      Map<String, Object> cart, Map<String, Object> order) {
            this.answer = answer;
            this.products = products == null ? new ArrayList<>() : products;
            this.traces = traces == null ? new ArrayList<>() : traces;
            this.cart = cart;
            this.order = order;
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

        public Map<String, Object> getCart() {
            return cart;
        }

        public Map<String, Object> getOrder() {
            return order;
        }
    }
}
