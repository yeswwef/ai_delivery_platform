package com.sky.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sky.ai.agent.SpringAiAgent;
import com.sky.context.BaseContext;
import com.sky.dto.AiCartAddDTO;
import com.sky.dto.AiChatDTO;
import com.sky.entity.AiMessage;
import com.sky.result.Result;
import com.sky.service.AiService;
import com.sky.service.HandoffService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Slf4j
@RestController
@RequestMapping("/user/ai")
public class AiController {

    private static final ExecutorService STREAM_POOL = Executors.newFixedThreadPool(4);
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Autowired
    private AiService aiService;

    @Autowired
    private HandoffService handoffService;

    @Autowired(required = false)
    private SpringAiAgent springAiAgent;

    @Autowired
    private com.sky.service.StoreQueryService storeQueryService;

    @Autowired
    private com.sky.service.StoreSwitchService storeSwitchService;

    @PostMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestBody AiChatDTO dto) {
        if (dto.getStoreId() != null) BaseContext.setStoreId(dto.getStoreId());
        Long userId = BaseContext.getCurrentId();
        log.info("AI chat userId={}, conversationId={}", userId, dto.getConversationId());
        return Result.success(aiService.chat(userId, dto));
    }

    /**
     * SSE 包装：先回 thinking，再把完整回答按块推给浏览器。
     * 说明：工具循环阶段仍需等待工具结果，delta 主要在最终回答阶段流式展示。
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody AiChatDTO dto, HttpServletResponse response) {
        Long userId = BaseContext.getCurrentId();
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/event-stream;charset=UTF-8");
        SseEmitter emitter = new SseEmitter(120000L);
        STREAM_POOL.submit(() -> {
            try {
                if (dto.getStoreId() != null) BaseContext.setStoreId(dto.getStoreId());
                sendText(emitter, "thinking", "正在思考");
                if (preferSync(dto.getMessage()) || aiService.isStoreNameOnly(dto.getMessage())) {
                    Map<String, Object> result = aiService.chat(userId, dto);
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("conversationId", result.get("conversationId"));
                    meta.put("intent", result.get("intent"));
                    meta.put("products", result.get("products"));
                    meta.put("sources", result.get("sources"));
                    meta.put("confirm", result.get("confirm"));
                    meta.put("orderConfirm", result.get("orderConfirm"));
                    meta.put("runId", result.get("runId"));
                    meta.put("cart", result.get("cart"));
                    meta.put("order", result.get("order"));
                    meta.put("storeSwitch", result.get("storeSwitch"));
                    meta.put("toolCalls", result.get("toolCalls"));
                    meta.put("mode", result.get("mode"));
                    meta.put("handoff", result.get("handoff"));
                    sendText(emitter, "meta", objectMapper.writeValueAsString(meta));

                    String answer = result.get("answer") == null ? "" : String.valueOf(result.get("answer"));
                    int step = 2;
                    for (int i = 0; i < answer.length(); i += step) {
                        String chunk = answer.substring(i, Math.min(answer.length(), i + step));
                        sendText(emitter, "delta", chunk);
                        Thread.sleep(18L);
                    }
                } else {
                    Map<String, Object> result = aiService.streamGeneral(userId, dto, chunk -> {
                        try {
                            sendText(emitter, "delta", chunk);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    });
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("conversationId", result.get("conversationId"));
                    meta.put("intent", result.get("intent"));
                    meta.put("products", result.get("products"));
                    meta.put("sources", result.get("sources"));
                    meta.put("runId", result.get("runId"));
                    meta.put("toolCalls", result.get("traces"));
                    if (meta.get("toolCalls") == null) {
                        meta.put("toolCalls", result.get("toolCalls"));
                    }
                    meta.put("mode", result.get("mode"));
                    meta.put("handoff", result.get("handoff"));
                    sendText(emitter, "meta", objectMapper.writeValueAsString(meta));
                }
                sendText(emitter, "done", "DONE");
                emitter.complete();
            } catch (Exception e) {
                log.warn("AI stream failed: {}", e.getMessage());
                try {
                    sendText(emitter, "error", "流式响应失败");
                } catch (Exception ignored) {
                }
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    /**
     * 确定性/需要卡片或知识库的分支仍走同步 chat，保证 confirm/cart/order/RAG 字段。
     * 其余问题交给 Spring AI 原生流式。
     */
    private boolean preferSync(String message) {
        if (message == null || message.trim().isEmpty()) {
            return true;
        }
        // 点名门店的公开查询走确定性分支，保证门店/菜品来自数据库
        try {
            if (storeQueryService.tryAnswer(message) != null) {
                return true;
            }
        } catch (Exception ignored) {
        }
        // 门店切换必须走同步分支，才能返回确认卡
        if (message.contains("\u5207\u5230") || message.contains("\u6362\u5230")
                || message.contains("\u5207\u6362\u5230") || message.contains("\u6362\u6210")) {
            return true;
        }
        String[] keys = {"购物车", "订单", "下单", "售后", "退款", "投诉", "什么模型", "你是谁",
                "转人工", "人工客服", "人工服务", "人工坐席", "找人工", "要人工", "人工介入",
                "加购", "加入购物车", "来一份", "再来一份", "配送费", "运费", "发票", "营业时间",
                "优惠", "团购券", "取消", "催单", "地址",
                // 菜品/属性类问题走确定性路由：能带 storeId 查库，且和上一轮保持同一链路，避免上下文断裂
                "菜品", "菜谱", "油炸", "辣", "推荐", "有什么菜"};
        for (String key : keys) {
            if (message.contains(key)) {
                return true;
            }
        }
        return message.matches(".*\\d+\\s*人.*") || message.contains("预算")
                || message.matches(".*\\d+\\s*(元|块).*");
    }

    private void sendText(SseEmitter emitter, String event, String text) throws Exception {
        emitter.send(SseEmitter.event().name(event)
                .data(text.getBytes(StandardCharsets.UTF_8), MediaType.TEXT_PLAIN));
    }

    /**
     * 仅供联调：验证 Spring AI 原生 stream() 是否支持工具调用。
     * 稳定后再替换正式 /chat/stream。
     */
    @PostMapping(value = "/chat/spring-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter springStream(@RequestBody AiChatDTO dto, HttpServletResponse response) {
        Long userId = BaseContext.getCurrentId();
        response.setCharacterEncoding("UTF-8");
        response.setContentType("text/event-stream;charset=UTF-8");
        SseEmitter emitter = new SseEmitter(120000L);
        STREAM_POOL.submit(() -> {
            try {
                springAiAgent.stream(userId,
                                dto.getConversationId() == null ? 0L : dto.getConversationId(),
                                dto.getMessage())
                        .subscribe(
                                delta -> {
                                    try {
                                        sendText(emitter, "delta", delta);
                                    } catch (Exception e) {
                                        emitter.completeWithError(e);
                                    }
                                },
                                error -> {
                                    log.warn("spring stream failed: {}", error.getMessage());
                                    try {
                                        sendText(emitter, "error", "stream failed");
                                    } catch (Exception ignored) {
                                    }
                                    emitter.completeWithError(error);
                                },
                                () -> {
                                    try {
                                        sendText(emitter, "done", "DONE");
                                    } catch (Exception ignored) {
                                    }
                                    emitter.complete();
                                });
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    @PostMapping("/store/switch")
    public Result<Map<String, Object>> switchStore(@RequestBody com.sky.dto.AiStoreSwitchDTO dto) {
        Long userId = BaseContext.getCurrentId();
        return Result.success(storeSwitchService.switchStore(userId, dto));
    }

    @PostMapping("/cart/add")
    public Result<Map<String, Object>> addCart(@RequestBody AiCartAddDTO dto) {
        Long userId = BaseContext.getCurrentId();
        try {
            return Result.success(aiService.addCart(userId, dto));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/order/submit")
    public Result<Map<String, Object>> submitOrder(@RequestBody(required = false) Map<String, String> body) {
        Long userId = BaseContext.getCurrentId();
        String remark = body == null ? null : body.get("remark");
        return Result.success(aiService.submitOrder(userId, remark));
    }

    @PostMapping("/feedback")
    public Result<String> feedback(@RequestBody Map<String, Object> body) {
        aiService.feedback(
                BaseContext.getCurrentId(),
                body.get("runId") == null ? null : Long.valueOf(String.valueOf(body.get("runId"))),
                body.get("conversationId") == null ? null : Long.valueOf(String.valueOf(body.get("conversationId"))),
                body.get("rating") == null ? "UNKNOWN" : String.valueOf(body.get("rating")),
                body.get("comment") == null ? null : String.valueOf(body.get("comment")));
        return Result.success("ok");
    }

    @GetMapping("/conversations")
    public Result<List<Map<String, Object>>> conversations(@RequestParam(defaultValue = "1") Long storeId) {
        Long userId = BaseContext.getCurrentId();
        return Result.success(aiService.conversations(userId, storeId));
    }

    @GetMapping("/history/{conversationId}")
    public Result<List<AiMessage>> history(@PathVariable Long conversationId,
                                           @RequestParam(defaultValue = "1") Long storeId) {
        Long userId = BaseContext.getCurrentId();
        return Result.success(aiService.history(userId, conversationId, storeId));
    }

    @PostMapping("/handoff/request")
    public Result<Map<String, Object>> handoffRequest(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = BaseContext.getCurrentId();
        try {
            Long conversationId = body == null || body.get("conversationId") == null
                    ? null : Long.valueOf(String.valueOf(body.get("conversationId")));
            if (conversationId == null) {
                return Result.error("缺少会话ID");
            }
            String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
            return Result.success(handoffService.requestManual(userId, conversationId, reason));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/handoff/status")
    public Result<Map<String, Object>> handoffStatus(@RequestParam Long conversationId) {
        Long userId = BaseContext.getCurrentId();
        try {
            return Result.success(handoffService.status(userId, conversationId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/handoff/cancel")
    public Result<Map<String, Object>> handoffCancel(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = BaseContext.getCurrentId();
        try {
            Long conversationId = body == null || body.get("conversationId") == null
                    ? null : Long.valueOf(String.valueOf(body.get("conversationId")));
            if (conversationId == null) {
                return Result.error("缺少会话ID");
            }
            return Result.success(handoffService.cancel(userId, conversationId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/handoff/message")
    public Result<AiMessage> handoffMessage(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = BaseContext.getCurrentId();
        try {
            Long conversationId = body == null || body.get("conversationId") == null
                    ? null : Long.valueOf(String.valueOf(body.get("conversationId")));
            if (conversationId == null) {
                return Result.error("缺少会话ID");
            }
            String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
            return Result.success(handoffService.userSendMessage(userId, conversationId, content));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/handoff/messages")
    public Result<List<AiMessage>> handoffMessages(@RequestParam Long conversationId,
                                                   @RequestParam(defaultValue = "0") Long afterId) {
        Long userId = BaseContext.getCurrentId();
        try {
            return Result.success(handoffService.userMessages(userId, conversationId, afterId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/handoff/rate")
    public Result<Map<String, Object>> handoffRate(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = BaseContext.getCurrentId();
        try {
            Long ticketId = body == null || body.get("ticketId") == null
                    ? null : Long.valueOf(String.valueOf(body.get("ticketId")));
            String rating = body == null || body.get("rating") == null ? null : String.valueOf(body.get("rating"));
            String comment = body == null || body.get("comment") == null ? null : String.valueOf(body.get("comment"));
            return Result.success(handoffService.rateTicket(userId, ticketId, rating, comment));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }
}
