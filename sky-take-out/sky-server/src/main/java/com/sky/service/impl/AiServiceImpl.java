package com.sky.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sky.ai.LlmClient;
import com.sky.ai.agent.AgentLoop;
import com.sky.ai.agent.SpringAiAgent;
import com.sky.ai.agent.SpringAiTools;
import com.sky.ai.agent.tool.ComboTool;
import com.sky.ai.intent.IntentClassifier;
import com.sky.agent.service.MultiAgentService;
import com.sky.dto.AiCartAddDTO;
import com.sky.dto.AiChatDTO;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.entity.AddressBook;
import com.sky.entity.AiConversation;
import com.sky.entity.AiKnowledgeChunk;
import com.sky.entity.AiMessage;
import com.sky.entity.AiRun;
import com.sky.entity.Dish;
import com.sky.entity.Setmeal;
import com.sky.entity.ShoppingCart;
import com.sky.ai.rag.RagHit;
import com.sky.ai.rag.RagRetriever;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.AiMapper;
import com.sky.mapper.AiOpsMapper;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.AiService;
import com.sky.service.OrderService;
import com.sky.service.StoreQueryService;
import com.sky.vo.OrderSubmitVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class AiServiceImpl implements AiService {

    @Autowired
    private AiMapper aiMapper;
    @Autowired
    private AiOpsMapper aiOpsMapper;
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private SetmealMapper setmealMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private AgentLoop agentLoop;

    @Autowired(required = false)
    private SpringAiAgent springAiAgent;
    @Autowired
    private ComboTool comboTool;
    @Autowired
    private RagRetriever ragRetriever;

    @Autowired(required = false)
    private MultiAgentService multiAgentService;

    @Value("${sky.ai.persona.name:真香 AI 管家}")
    private String personaName;

    @Value("${sky.ai.persona.roles:调度员,订单专家,售后专家,汇总员}")
    private String personaRoles;
    @Autowired
    private IntentClassifier intentClassifier;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private StoreQueryService storeQueryService;
    @Autowired
    private OrderService orderService;

    @Autowired
    private ChatMemory chatMemory;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final Pattern NUMBER = Pattern.compile("(\\d+)\\s*(份|个|只|杯|瓶)?");
    private static final Pattern PEOPLE = Pattern.compile("(\\d+)\\s*人");
    private static final Pattern BUDGET = Pattern.compile("(\\d+)\\s*(元|块)");

    @Override
    @Transactional
    public Map<String, Object> chat(Long userId, AiChatDTO dto) {
        String message = dto.getMessage() == null ? "" : dto.getMessage().trim();
        boolean memorySavedByAgent = false;
        if (message.isEmpty()) {
            throw new IllegalArgumentException("消息不能为空");
        }
        long start = System.currentTimeMillis();
        Long storeId = dto.getStoreId() == null ? 1L : dto.getStoreId();
        AiConversation conversation = resolveConversation(userId, dto.getConversationId(), message, storeId);
        List<AiMessage> history = aiMapper.listMessages(conversation.getId());
        List<AiMessage> memoryHistory = memoryHistory(conversation.getId());
        if (!memoryHistory.isEmpty()) {
            history = memoryHistory;
        }
        log.info("chat conversation={} memoryHistory={} history={}", conversation.getId(),
                memoryHistory.size(), history.size());

        AiMessage userMessage = AiMessage.builder()
                .conversationId(conversation.getId())
                .role("user")
                .content(message)
                .build();
        aiMapper.insertMessage(userMessage);
        saveSlots(conversation.getId(), message);

        List<AiKnowledgeChunk> chunks = rankChunks(message, storeId);
        List<Map<String, Object>> products = loadProducts(message, storeId);
        List<Map<String, Object>> cartItems = aiMapper.cartItems(userId);
        Map<String, Object> order = aiMapper.latestOrder(userId);

        // 规则只做兜底：先算一份，模型给出明确标签时以模型为准。
        boolean identityIntent = message.contains("什么模型") || message.contains("你是谁")
                || message.contains("你叫什么") || message.contains("大模型");
        boolean greetingIntent = message.matches("^(你好|您好|hi|hello|嗨|在吗).*");
        boolean followUpIntent = message.contains("刚刚") || message.contains("刚才")
                || message.contains("之前") || message.contains("我说过")
                || message.contains("上面") || message.contains("前面") || message.contains("还记得");
        boolean afterSaleIntent = isHandoffIntent(message);
        boolean cartIntent = message.contains("购物车");
        boolean lastOrderContext = history.stream().anyMatch(m -> "assistant".equals(m.getRole())
                && m.getContent() != null && (m.getContent().contains("订单") || m.getContent().contains("待付款")
                || m.getContent().contains("待接单") || m.getContent().contains("派送中")));
        boolean orderIntent = message.contains("订单") || message.contains("到哪") || message.contains("配送状态");
        boolean orderDetailIntent = (message.contains("菜") || message.contains("明细") || message.contains("内容")
                || message.contains("吃了什么") || message.contains("点了什么"))
                && (message.contains("订单") || message.contains("这单") || message.contains("这笔")
                || message.contains("刚才") || lastOrderContext);
        boolean addIntent = message.contains("加购") || message.contains("加入购物车")
                || message.contains("来一份") || message.contains("再来一份") || message.contains("加上");
        boolean comboIntent = message.contains("人") && (message.contains("吃") || message.contains("推荐")
                || message.contains("配") || message.contains("预算") || message.contains("元") || message.contains("块"));
        boolean placeOrderIntent = isPlaceOrderIntent(message);
        boolean metaIntent = message.contains("几个角色") || message.contains("什么角色")
                || message.contains("怎么组成") || message.contains("系统架构")
                || message.contains("你怎么工作") || message.contains("哪些能力");

        // 小模型先判意图，失败/UNKNOWN 时保留上面的规则结果兜底。
        String aiIntent = intentClassifier.classify(message);
        if (!"UNKNOWN".equals(aiIntent)) {
            identityIntent = "IDENTITY".equals(aiIntent);
            greetingIntent = "GREETING".equals(aiIntent);
            followUpIntent = "FOLLOW_UP".equals(aiIntent);
            // 售后是安全分支：规则命中就保留，模型只负责补充，不能把售后降级成普通知识问答。
            afterSaleIntent = afterSaleIntent || "AFTER_SALE".equals(aiIntent);
            cartIntent = "CART".equals(aiIntent);
            orderIntent = "ORDER_STATUS".equals(aiIntent);
            orderDetailIntent = "ORDER_DETAIL".equals(aiIntent);
            addIntent = "ADD_ITEM".equals(aiIntent);
            comboIntent = "COMBO".equals(aiIntent);
            placeOrderIntent = "PLACE_ORDER".equals(aiIntent);
            metaIntent = "META".equals(aiIntent) || metaIntent;
        }
        boolean complexIntent = "COMPLEX".equals(aiIntent) || isComplexRequest(message);
        // META 是“问系统自己”，不能被“退款/订单”等业务词抢走。
        if (metaIntent) {
            afterSaleIntent = false;
            orderIntent = false;
            orderDetailIntent = false;
            cartIntent = false;
            placeOrderIntent = false;
            comboIntent = false;
            complexIntent = false;
        }

        Map<String, Object> storeAnswer = (!metaIntent && !complexIntent)
                ? storeQueryService.tryAnswer(message, history) : null;
        String clarifyAnswer = (!metaIntent && !complexIntent && storeAnswer == null)
                ? clarifyQuestion(message, orderDetailIntent, orderIntent, afterSaleIntent, order, lastOrderContext)
                : null;

        Map<String, Object> combo = comboIntent ? buildCombo(message, storeId) : null;
        Map<String, Object> orderConfirm = null;
        if (cartIntent || orderIntent || identityIntent || greetingIntent || afterSaleIntent || metaIntent) {
            products = new ArrayList<>();
        }

        // 复杂问题直接走 P4 多智能体协作；不再让用户跳到另一个页面。
        Map<String, Object> collab = null;
        if (complexIntent && llmClient.enabled() && multiAgentService != null) {
            try {
                collab = multiAgentService.collab(userId, message);
            } catch (Exception e) {
                log.warn("multi agent collab failed, fallback to single agent: {}", e.getMessage());
            }
        }

        Map<String, Object> confirm = null;
        String tool = "knowledge";
        String answer = "";
        List<Map<String, Object>> traces = new ArrayList<>();
        List<Map<String, Object>> sources = new ArrayList<>();
        for (AiKnowledgeChunk chunk : chunks) {
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("title", chunk.getTitle());
            source.put("content", chunk.getContent());
            sources.add(source);
        }

        if (collab != null) {
            answer = String.valueOf(collab.getOrDefault("result", "多智能体没有返回结果"));
            tool = "multiAgent";
            Object agents = collab.get("agents");
            if (agents instanceof List) {
                traces = (List<Map<String, Object>>) agents;
            }
            products = new ArrayList<>();
            sources.clear();
        } else if (storeAnswer != null) {
            answer = String.valueOf(storeAnswer.getOrDefault("answer", ""));
            tool = "store";
            Object items = storeAnswer.get("products");
            products = items instanceof List ? (List<Map<String, Object>>) items : new ArrayList<>();
            Object storeTraces = storeAnswer.get("traces");
            traces = storeTraces instanceof List ? (List<Map<String, Object>>) storeTraces : new ArrayList<>();
            sources.clear();
        } else if (clarifyAnswer != null) {
            answer = clarifyAnswer;
            tool = "clarify";
            products = new ArrayList<>();
            sources.clear();
        } else if (greetingIntent) {
            answer = "你好，我是" + personaName + "。可以帮你配餐、加购、查订单、问配送和售后。";
            tool = "";
            products = new ArrayList<>();
            sources.clear();
        } else if (followUpIntent && followUpAnswerFromDb(conversation.getId(), message) != null) {
            answer = followUpAnswerFromDb(conversation.getId(), message);
            tool = "memory";
        } else if (metaIntent) {
            answer = personaAnswer();
            tool = "identity";
            products = new ArrayList<>();
            sources.clear();
        } else if (identityIntent) {
            answer = personaAnswer();
            tool = "identity";
        } else if (afterSaleIntent) {
            if (message.contains("拉肚子") || message.contains("吃坏") || message.contains("不舒服")
                    || message.contains("异物") || message.contains("食品安全") || message.contains("吃出")) {
                answer = "如果食用后出现不适，请先保留餐品、订单号和照片，必要时及时就医；"
                        + "我可以帮你登记转人工核实，不自行承诺赔偿。";
            } else if (message.contains("投诉")) {
                answer = "投诉已记录。请把订单号或下单手机号发我，我帮你转人工核实处理。";
            } else if (message.contains("退款")) {
                answer = "退款需要人工核实订单状态和支付渠道。请把订单号发我，我帮你登记转人工。";
            } else {
                answer = "少送、撒漏、售后这类问题需要人工核实，我可以帮你转人工；"
                        + "你可以在“我的订单”里发起售后，或把订单号发给我登记。";
            }
            tool = "handoffToHuman";
        } else if (placeOrderIntent) {
            orderConfirm = buildOrderConfirm(userId);
            if (orderConfirm == null) {
                answer = "购物车还是空的，先告诉我想吃什么，我帮你加购后再下单。";
                tool = "previewOrder";
                orderConfirm = new LinkedHashMap<>();
                orderConfirm.put("empty", true);
            } else if (orderConfirm.containsKey("error")) {
                answer = String.valueOf(orderConfirm.get("error"));
                tool = "previewOrder";
            } else {
                answer = "共 " + orderConfirm.get("count") + " 件，合计 ¥" + orderConfirm.get("total")
                        + "，送到「" + orderConfirm.get("addressLine") + "」。确认下单吗？";
                tool = "previewOrder";
                products = new ArrayList<>();
                sources.clear();
            }
        } else if (addIntent) {
            Map<String, Object> matched = findProductByName(message, storeId);
            if (matched != null) {
                int quantity = parseQuantity(message);
                confirm = new LinkedHashMap<>(matched);
                confirm.put("quantity", quantity);
                answer = "找到「" + matched.get("name") + "」（¥" + matched.get("price")
                        + "）。确认加入购物车吗？";
                tool = "addToCartPreview";
                products = new ArrayList<>();
            } else {
                answer = "你想加哪一道？可以从下面选一个，或者直接说菜名。";
                tool = "searchMenu";
            }
        } else if (cartIntent) {
            answer = cartAnswer(cartItems);
            tool = "getCart";
        } else if (orderDetailIntent) {
            Long orderId = order == null || order.get("id") == null ? null : ((Number) order.get("id")).longValue();
            List<Map<String, Object>> orderItems = orderId == null ? new ArrayList<>() : aiMapper.orderItems(orderId);
            answer = orderDetailAnswer(order, orderItems, history, message);
            tool = "getOrderItems";
            products = new ArrayList<>();
            sources.clear();
        } else if (orderIntent) {
            answer = orderAnswer(order);
            tool = "getLatestOrder";
        } else if (combo != null) {
            products = (List<Map<String, Object>>) combo.get("products");
            answer = (String) combo.get("answer");
            tool = "recommendCombo";
            sources.clear();
        } else if (message.contains("退款") && (message.contains("多久") || message.contains("几天")
                || message.contains("到账") || message.contains("时效"))) {
            answer = "退款审核通过后原路退回：微信支付一般 1-3 个工作日到账，银行卡 3-7 个工作日，"
                    + "具体以支付渠道为准；超时未到账可以把订单号发我，我帮你转人工核查。";
            tool = "ragAnswer";
        } else if (message.contains("多久") && (message.contains("送到") || message.contains("送达")
                || message.contains("配送"))) {
            answer = "配送范围约 3 公里，配送费 6 元，预计 30-40 分钟送达；高峰期可能延迟。";
            tool = "ragAnswer";
        } else if (followUpIntent && followUpAnswer(message, history) != null) {
            answer = followUpAnswer(message, history);
            tool = "memory";
        } else if (!followUpIntent && isFaqIntent(message)) {
            answer = ragAnswer(chunks);
            tool = "ragAnswer";
        } else {
            SpringAiAgent.Result springAgent = springAiAgent == null ? null
                    : springAiAgent.run(userId, conversation.getId(), message);
            AgentLoop.Result agent = null;
            if (springAgent != null && springAgent.getAnswer() != null && !springAgent.getAnswer().trim().isEmpty()) {
                answer = springAgent.getAnswer();
                products = springAgent.getProducts();
                traces = springAgent.getTraces();
                tool = "agent";
                memorySavedByAgent = true;
            } else {
                agent = agentLoop.run(userId, message, history);
            }
            if (agent != null && agent.getAnswer() != null && !agent.getAnswer().trim().isEmpty()) {
                answer = agent.getAnswer();
                products = agent.getProducts();
                traces = agent.getTraces();
                tool = "agent";
            } else if (!"agent".equals(tool)) {
                answer = localAnswer(message, chunks, products);
                tool = "searchMenu+knowledge";
            }
        }

        if (orderDetailIntent) {
            Long finalOrderId = order == null || order.get("id") == null ? null : ((Number) order.get("id")).longValue();
            List<Map<String, Object>> finalItems = finalOrderId == null ? new ArrayList<>() : aiMapper.orderItems(finalOrderId);
            if (!containsAnyItem(answer, finalItems)) {
                answer = orderItemsFallback(order, finalItems);
            }
        }
        if (hasTool(traces, "searchMenu") && !products.isEmpty()) {
            String prefix = "";
            if (message.contains("招牌") || message.contains("推荐")) {
                prefix = "招牌推荐：";
            }
            if (message.contains("不辣") || message.contains("清淡")) {
                prefix = "不辣/清淡可选：";
            }
            answer = prefix + menuAnswer(products);
            sources.clear();
        }
        if ("knowledge".equals(tool)) {
            tool = "ragAnswer";
        }
        if (!"ragAnswer".equals(tool) && !"agent".equals(tool)) {
            sources.clear();
        }
        // 来源只放在 sources 字段供前端展示，不拼进回答正文。

        // 业务工具结果已经确定性生成，不再让模型二次改写；只有纯问答才润色
        if (traces.isEmpty() && !identityIntent && !metaIntent && collab == null
                && !afterSaleIntent && !cartIntent && !orderIntent && !orderDetailIntent
                && !"memory".equals(tool) && !"ragAnswer".equals(tool)
                && orderConfirm == null && confirm == null && combo == null && llmClient.enabled()) {
            String polished = llmClient.chat(systemPrompt(), buildPrompt(message, chunks, products, cartItems, order));
            if (polished != null && !polished.trim().isEmpty()) {
                answer = polished;
            }
        }
        String intent = collab != null ? "multiAgent" : clarifyAnswer != null ? "clarify" : metaIntent ? "meta"
                : "memory".equals(tool) ? "memory"
                : identityIntent ? "identity" : greetingIntent ? "agent" : afterSaleIntent ? "handoff" : cartIntent ? "cart"
                : orderIntent ? "order" : placeOrderIntent ? "orderConfirm" : confirm != null ? "add" : combo != null ? "combo"
                : !traces.isEmpty() ? (hasTool(traces, "searchMenu") ? "menu"
                    : hasTool(traces, "getLatestOrder") ? "order" : "agent") : "knowledge";

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("intent", intent);
        meta.put("products", products);
        meta.put("orderConfirm", orderConfirm);
        meta.put("confirm", confirm);
        meta.put("order", order);
        meta.put("personaRoles", personaRoles);
        if (collab != null) {
            meta.put("agents", collab.get("agents"));
            meta.put("collabPlan", collab.get("plan"));
        }
        if (cartIntent || confirm != null) {
            meta.put("cart", cartSummary(cartItems));
            meta.put("showCart", true);
        }

        String sourcesJson = chunks.isEmpty() ? null : toJson(sources);
        AiMessage assistant = AiMessage.builder()
                .conversationId(conversation.getId())
                .role("assistant")
                .content(answer)
                .sourcesJson(sourcesJson)
                .metaJson(toJson(meta))
                .build();
        aiMapper.insertMessage(assistant);
        aiMapper.touchConversation(conversation.getId());
        AiRun run = AiRun.builder()
                .conversationId(conversation.getId())
                .messageId(assistant.getId())
                .userId(userId)
                .intent(intent)
                .toolName(tool)
                .mode(llmClient.enabled() ? "llm" : "local")
                .model(llmClient.enabled() ? "deepseek-chat" : "local-template")
                .ragUsed(chunks.isEmpty() ? 0 : 1)
                .toolCount(traces.size())
                .latencyMs((int) (System.currentTimeMillis() - start))
                .firstTokenMs(0)
                .promptTokens(estimateTokens(message))
                .completionTokens(estimateTokens(answer))
                .status("SUCCESS")
                .build();
        aiOpsMapper.insertRun(run);

        // 确定性工具分支也留痕，Ops 才能看到 recommendCombo/getCart/getLatestOrder
        if (traces.isEmpty() && !identityIntent && !"agent".equals(tool) && !"knowledge".equals(tool)) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("message", message);
            Map<String, Object> traceResult = new LinkedHashMap<>();
            traceResult.put("answer", answer);
            traceResult.put("products", products);
            traceResult.put("cart", cartItems);
            traceResult.put("order", order);
            Map<String, Object> trace = new LinkedHashMap<>();
            trace.put("name", tool);
            trace.put("args", args);
            trace.put("result", traceResult);
            trace.put("status", "SUCCESS");
            trace.put("latencyMs", System.currentTimeMillis() - start);
            traces.add(trace);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversation.getId());
        result.put("toolCalls", traces);
        result.put("answer", answer);
        result.put("sources", sources);
        result.put("products", products);
        result.put("cart", cartIntent ? cartSummary(cartItems) : null);
        result.put("confirm", confirm);
        result.put("orderConfirm", orderConfirm);
        result.put("order", order);
        result.put("intent", intent);
        result.put("aiIntent", aiIntent);
        result.put("orderDetailIntent", orderDetailIntent);
        if (orderDetailIntent) {
            Long debugOrderId = order == null || order.get("id") == null ? null : ((Number) order.get("id")).longValue();
            result.put("orderItems", debugOrderId == null ? new ArrayList<>() : aiMapper.orderItems(debugOrderId));
        }
        result.put("mode", llmClient.enabled() ? "llm" : "local");
        result.put("runId", run.getId());

        if (!traces.isEmpty()) {
            for (Map<String, Object> trace : traces) {
                Number traceLatency = trace.get("latencyMs") instanceof Number
                        ? (Number) trace.get("latencyMs") : null;
                aiMapper.insertToolCall(run.getId(), conversation.getId(), assistant.getId(),
                        String.valueOf(trace.get("name")), message,
                        summary(String.valueOf(trace.get("args")), trace.get("result")),
                        String.valueOf(trace.get("status")),
                        traceLatency == null ? 0 : traceLatency.intValue());
            }
        } else {
            aiMapper.insertToolCall(run.getId(), conversation.getId(), assistant.getId(), tool, message,
                    summary(tool, result), "SUCCESS", (int) (System.currentTimeMillis() - start));
        }
        if (!memorySavedByAgent) {
            try {
                chatMemory.add(String.valueOf(conversation.getId()),
                        java.util.Arrays.asList(new UserMessage(message), new AssistantMessage(answer)));
            } catch (Exception e) {
                log.warn("统一 ChatMemory 写入失败: {}", e.getMessage());
            }
        }
        return result;
    }

    @Override
    public Map<String, Object> streamGeneral(Long userId, AiChatDTO dto, Consumer<String> onDelta) {
        if (springAiAgent == null) {
            throw new IllegalStateException("Spring AI 未启用");
        }
        String message = dto.getMessage() == null ? "" : dto.getMessage();
        Long storeId = dto.getStoreId() == null ? 1L : dto.getStoreId();
        AiConversation conversation = resolveConversation(userId, dto.getConversationId(), message, storeId);

        AiMessage userMsg = new AiMessage();
        userMsg.setConversationId(conversation.getId());
        userMsg.setRole("user");
        userMsg.setContent(message);
        aiMapper.insertMessage(userMsg);

        long start = System.currentTimeMillis();
        long[] firstToken = {-1L};
        StringBuilder answer = new StringBuilder();
        SpringAiTools.Collected collected = new SpringAiTools.Collected();
        try {
            springAiAgent.stream(userId, conversation.getId(), message, collected)
                    .doOnNext(chunk -> {
                        if (chunk == null || chunk.isEmpty()) {
                            return;
                        }
                        if (firstToken[0] < 0) {
                            firstToken[0] = System.currentTimeMillis() - start;
                        }
                        answer.append(chunk);
                        if (onDelta != null) {
                            onDelta.accept(chunk);
                        }
                    })
                    .blockLast();
        } catch (Exception e) {
            log.warn("Spring AI 原生流式失败: {}", e.getMessage());
        }

        SpringAiTools.clear();

        if (answer.length() == 0) {
            answer.append("抱歉，我暂时没想好，换个问法试试。");
        }

        AiMessage assistant = new AiMessage();
        assistant.setConversationId(conversation.getId());
        assistant.setRole("assistant");
        assistant.setContent(answer.toString());
        aiMapper.insertMessage(assistant);
        aiMapper.touchConversation(conversation.getId());

        int toolCount = collected.traces == null ? 0 : collected.traces.size();
        AiRun run = AiRun.builder()
                .conversationId(conversation.getId())
                .messageId(assistant.getId())
                .userId(userId)
                .intent("agent")
                .toolName("agent")
                .mode("llm")
                .model("deepseek-chat")
                .ragUsed(0)
                .toolCount(toolCount)
                .latencyMs((int) (System.currentTimeMillis() - start))
                .firstTokenMs(firstToken[0] < 0 ? 0 : (int) firstToken[0])
                .promptTokens(0)
                .completionTokens(0)
                .status("SUCCESS")
                .build();
        aiOpsMapper.insertRun(run);

        if (collected.traces != null) {
            for (Map<String, Object> trace : collected.traces) {
                Object latency = trace.get("latencyMs");
                int cost = latency instanceof Number ? ((Number) latency).intValue() : 0;
                aiMapper.insertToolCall(run.getId(), conversation.getId(), assistant.getId(),
                        String.valueOf(trace.get("name")), message,
                        summary(String.valueOf(trace.get("args")), trace.get("result")),
                        String.valueOf(trace.get("status")), cost);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversation.getId());
        result.put("runId", run.getId());
        result.put("intent", "agent");
        result.put("answer", answer.toString());
        result.put("products", collected.products);
        result.put("traces", collected.traces);
        result.put("cart", collected.cart);
        result.put("order", collected.order);
        result.put("sources", new ArrayList<>());
        result.put("mode", "llm");
        return result;
    }

    @Override
    public void feedback(Long userId, Long runId, Long conversationId, String rating, String comment) {
        aiOpsMapper.insertFeedback(runId, conversationId, null, userId, rating, comment);
    }

    @Override
    public Map<String, Object> addCart(Long userId, AiCartAddDTO dto) {
        if (dto == null || (dto.getDishId() == null && dto.getSetmealId() == null)) {
            throw new IllegalArgumentException("请指定菜品或套餐");
        }
        int quantity = dto.getQuantity() == null ? 1 : Math.max(1, Math.min(9, dto.getQuantity()));
        ShoppingCart cart = new ShoppingCart();
        cart.setUserId(userId);
        String name;
        String image;
        BigDecimal amount;
        if (dto.getDishId() != null) {
            Dish dish = dishMapper.getById(dto.getDishId());
            if (dish == null || dish.getStatus() == null || dish.getStatus() != 1) {
                throw new IllegalArgumentException("菜品不存在或已下架");
            }
            cart.setDishId(dish.getId());
            name = dish.getName();
            image = dish.getImage();
            amount = dish.getPrice();
        } else {
            Setmeal setmeal = setmealMapper.getById(dto.getSetmealId());
            if (setmeal == null || setmeal.getStatus() == null || setmeal.getStatus() != 1) {
                throw new IllegalArgumentException("套餐不存在或已下架");
            }
            cart.setSetmealId(setmeal.getId());
            name = setmeal.getName();
            image = setmeal.getImage();
            amount = setmeal.getPrice();
        }

        ShoppingCart query = new ShoppingCart();
        query.setUserId(userId);
        query.setDishId(cart.getDishId());
        query.setSetmealId(cart.getSetmealId());
        List<ShoppingCart> exists = shoppingCartMapper.list(query);
        if (exists != null && !exists.isEmpty()) {
            ShoppingCart old = exists.get(0);
            old.setNumber(Math.min(99, old.getNumber() + quantity));
            shoppingCartMapper.updateNumberById(old);
        } else {
            cart.setName(name);
            cart.setImage(image);
            cart.setAmount(amount);
            cart.setNumber(quantity);
            cart.setCreateTime(LocalDateTime.now());
            shoppingCartMapper.insert(cart);
        }

        List<Map<String, Object>> items = aiMapper.cartItems(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("message", "已加入购物车");
        result.put("cart", cartSummary(items));
        return result;
    }

    @Override
    public List<AiMessage> history(Long userId, Long conversationId, Long storeId) {
        AiConversation conversation = aiMapper.getConversation(conversationId, userId, storeId);
        if (conversation == null) {
            return new ArrayList<>();
        }
        return aiMapper.listMessages(conversationId);
    }

    @Override
    public List<Map<String, Object>> conversations(Long userId, Long storeId) {
        return aiMapper.listConversations(userId, storeId);
    }

    private AiConversation resolveConversation(Long userId, Long id, String message, Long storeId) {
        if (id != null) {
            AiConversation exists = aiMapper.getConversation(id, userId, storeId);
            if (exists != null) {
                return exists;
            }
        }
        String title = message.length() > 20 ? message.substring(0, 20) : message;
        AiConversation conversation = AiConversation.builder().userId(userId).storeId(storeId).title(title).build();
        aiMapper.insertConversation(conversation);
        return conversation;
    }

    private String personaAnswer() {
        String roles = personaRoles == null || personaRoles.trim().isEmpty()
                ? "调度员、订单专家、售后专家、汇总员" : personaRoles.trim();
        return "我是" + personaName + "，底层由 DeepSeek 大模型提供理解与生成能力。"
                + "当前不是单一角色，而是由 " + roles + " 协作："
                + "简单问题我直接回答；涉及查订单、取消、退款、售后等多个业务域时，"
                + "我会先拆任务，再让对应专家分别查数据和规则，最后汇总成一条结论。"
                + "价格、库存和订单状态都以工具和数据库为准，不会凭空编造。";
    }

    /**
     * 复杂请求兜底：同时涉及两个以上业务域，才交给多智能体，避免简单问题变慢。
     */
    private boolean isComplexRequest(String message) {
        if (message == null || message.length() < 18) {
            return false;
        }
        int domains = 0;
        if (message.contains("订单") || message.contains("购物车") || message.contains("我的单")) {
            domains++;
        }
        if (message.contains("退款") || message.contains("售后") || message.contains("取消")
                || message.contains("投诉")) {
            domains++;
        }
        if (message.contains("菜") || message.contains("配餐") || message.contains("推荐")
                || message.contains("预算")) {
            domains++;
        }
        if (message.contains("催") || message.contains("骑手") || message.contains("配送")
                || message.contains("送到")) {
            domains++;
        }
        return domains >= 2;
    }

    private boolean isPlaceOrderIntent(String message) {
        if (message.contains("取消")) {
            return false;
        }
        return message.contains("下单") || message.contains("提交订单")
                || message.contains("去结算") || message.contains("帮我买")
                || message.contains("确认购买");
    }

    /**
     * 生成“确认下单”预览：只读购物车和默认地址，不创建订单。
     */
    private Map<String, Object> buildOrderConfirm(Long userId) {
        ShoppingCart query = new ShoppingCart();
        query.setUserId(userId);
        List<ShoppingCart> cart = shoppingCartMapper.list(query);
        if (cart == null || cart.isEmpty()) {
            return null;
        }
        AddressBook filter = new AddressBook();
        filter.setUserId(userId);
        filter.setIsDefault(1);
        List<AddressBook> addresses = addressBookMapper.list(filter);
        if (addresses == null || addresses.isEmpty()) {
            filter.setIsDefault(null);
            addresses = addressBookMapper.list(filter);
        }
        if (addresses == null || addresses.isEmpty()) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", "还没有收货地址，请先在“我的-地址管理”里添加地址。");
            return error;
        }
        AddressBook address = addresses.get(0);
        BigDecimal goods = BigDecimal.ZERO;
        int count = 0;
        List<Map<String, Object>> items = new ArrayList<>();
        for (ShoppingCart item : cart) {
            int number = item.getNumber() == null ? 1 : item.getNumber();
            BigDecimal amount = item.getAmount() == null ? BigDecimal.ZERO : item.getAmount();
            goods = goods.add(amount.multiply(BigDecimal.valueOf(number)));
            count += number;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", item.getName());
            row.put("number", number);
            row.put("amount", amount);
            row.put("image", item.getImage());
            items.add(row);
        }
        BigDecimal delivery = BigDecimal.valueOf(6);
        BigDecimal pack = BigDecimal.valueOf(count);
        BigDecimal total = goods.add(delivery).add(pack);
        String addressLine = nullToEmpty(address.getProvinceName()) + nullToEmpty(address.getCityName())
                + nullToEmpty(address.getDistrictName()) + nullToEmpty(address.getDetail());

        Map<String, Object> confirm = new LinkedHashMap<>();
        confirm.put("items", items);
        confirm.put("count", count);
        confirm.put("goodsAmount", goods);
        confirm.put("packAmount", pack);
        confirm.put("deliveryFee", delivery);
        confirm.put("total", total);
        confirm.put("addressBookId", address.getId());
        confirm.put("addressLine", addressLine);
        confirm.put("consignee", address.getConsignee());
        confirm.put("phone", address.getPhone());
        return confirm;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    @Override
    @Transactional
    public Map<String, Object> previewOrder(Long userId) {
        return buildOrderConfirm(userId);
    }

    @Override
    public Map<String, Object> submitOrder(Long userId, String remark) {
        Map<String, Object> confirm = buildOrderConfirm(userId);
        if (confirm == null) {
            throw new IllegalStateException("购物车是空的");
        }
        if (confirm.containsKey("error")) {
            throw new IllegalStateException(String.valueOf(confirm.get("error")));
        }
        OrdersSubmitDTO dto = new OrdersSubmitDTO();
        dto.setAddressBookId((Long) confirm.get("addressBookId"));
        dto.setPayMethod(1);
        dto.setRemark(remark == null || remark.trim().isEmpty() ? "AI 助手下单" : remark.trim());
        dto.setEstimatedDeliveryTime(LocalDateTime.now().plusHours(1));
        dto.setDeliveryStatus(1);
        dto.setTablewareNumber(0);
        dto.setTablewareStatus(0);
        dto.setPackAmount(((BigDecimal) confirm.get("packAmount")).intValue());
        dto.setAmount((BigDecimal) confirm.get("total"));
        OrderSubmitVO vo = orderService.submit(dto);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", vo.getId());
        result.put("orderNumber", vo.getOrderNumber());
        result.put("amount", vo.getOrderAmount());
        return result;
    }

    private List<AiKnowledgeChunk> rankChunks(String message, Long storeId) {
        try {
            List<RagHit> hits = ragRetriever.search(message, 3, storeId);
            if (!hits.isEmpty()) {
                RagHit top = hits.get(0);
                // 相关性阈值：dense 与 BM25 都很弱时不硬答，避免拿无关知识块拼答案。
                if (top.getDenseScore() < 0.30 && top.getSparseScore() < 0.5) {
                    log.info("rag no relevant hit: dense={}, sparse={}", top.getDenseScore(), top.getSparseScore());
                    return Collections.emptyList();
                }
                List<AiKnowledgeChunk> chunks = new ArrayList<>();
                for (RagHit hit : hits) {
                    chunks.add(hit.getChunk());
                }
                return chunks;
            }
        } catch (Exception e) {
            log.warn("vector rag failed, fallback keyword: {}", e.getMessage());
        }
        return keywordRank(message);
    }

    /**
     * 兜底：向量库未重建/Ollama 不可用时仍能回答 FAQ。
     */
    private List<AiKnowledgeChunk> keywordRank(String message) {
        List<AiKnowledgeChunk> all = aiMapper.listChunks();
        List<AiKnowledgeChunk> scored = new ArrayList<>();
        for (AiKnowledgeChunk chunk : all) {
            int score = message.contains(chunk.getTitle()) ? 3 : 0;
            String keywords = chunk.getKeywords();
            if (keywords != null) {
                for (String word : keywords.split(",")) {
                    if (!word.trim().isEmpty() && message.contains(word.trim())) {
                        score += 2;
                    }
                }
            }
            if (score > 0) {
                scored.add(chunk);
            }
        }
        scored.sort((a, b) -> Integer.compare(scoreOf(message, b), scoreOf(message, a)));
        return scored.size() > 3 ? scored.subList(0, 3) : scored;
    }

    private int scoreOf(String message, AiKnowledgeChunk chunk) {
        int score = message.contains(chunk.getTitle()) ? 3 : 0;
        String keywords = chunk.getKeywords();
        if (keywords == null) {
            return score;
        }
        for (String word : keywords.split(",")) {
            if (!word.isBlank() && message.contains(word.trim())) {
                score += 2;
            }
        }
        return score;
    }

    private List<Map<String, Object>> loadProducts(String message, Long storeId) {
        List<Map<String, Object>> products = new ArrayList<>();
        boolean recommend = message.contains("推荐") || message.contains("吃什么") || message.contains("招牌")
                || message.contains("套餐") || message.contains("便宜") || message.contains("不辣");
        List<Map<String, Object>> dishes;
        if (recommend) {
            dishes = aiMapper.topDishes(4, storeId);
        } else {
            String keyword = cleanKeyword(message);
            dishes = keyword.isEmpty() ? aiMapper.topDishes(3, storeId) : aiMapper.searchDishes(keyword, storeId);
            if (dishes.isEmpty()) {
                dishes = aiMapper.topDishes(3, storeId);
            }
        }
        for (Map<String, Object> row : dishes) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("type", "dish");
            products.add(item);
        }
        if (recommend) {
            for (Map<String, Object> row : aiMapper.topSetmeals(2, storeId)) {
                Map<String, Object> item = new LinkedHashMap<>(row);
                item.put("type", "setmeal");
                products.add(item);
            }
        }
        return products;
    }

    private String cleanKeyword(String message) {
        String keyword = message;
        for (String remove : new String[]{"我想", "我要", "想吃", "来个", "来一份", "推荐", "有什么", "帮我", "可以", "吗", "？", "?", "。", "，"}) {
            keyword = keyword.replace(remove, " ");
        }
        keyword = keyword.trim();
        return keyword.length() > 12 ? keyword.substring(0, 12) : keyword;
    }

    private Map<String, Object> findProductByName(String message, Long storeId) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> row : aiMapper.topDishes(60, storeId)) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("type", "dish");
            all.add(item);
        }
        for (Map<String, Object> row : aiMapper.topSetmeals(20, storeId)) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("type", "setmeal");
            all.add(item);
        }
        for (Map<String, Object> item : all) {
            String name = Objects.toString(item.get("name"), "");
            if (!name.isEmpty() && message.contains(name)) {
                return item;
            }
        }
        return null;
    }

    private int parseQuantity(String message) {
        Matcher matcher = NUMBER.matcher(message);
        if (matcher.find()) {
            try {
                return Math.max(1, Math.min(9, Integer.parseInt(matcher.group(1))));
            } catch (NumberFormatException ignored) {
            }
        }
        return 1;
    }

    private Map<String, Object> buildCombo(String message, Long storeId) {
        Matcher peopleMatcher = PEOPLE.matcher(message);
        Matcher budgetMatcher = BUDGET.matcher(message);
        int people = peopleMatcher.find() ? Integer.parseInt(peopleMatcher.group(1)) : 1;
        BigDecimal budget = budgetMatcher.find() ? new BigDecimal(budgetMatcher.group(1)) : BigDecimal.ZERO;
        boolean noSpicy = message.contains("不辣") || message.contains("不吃辣") || message.contains("不要辣")
                || message.contains("清淡") || message.contains("儿童");
        Boolean spicy = noSpicy ? Boolean.FALSE
                : (message.contains("吃辣") || message.contains("辣")) ? Boolean.TRUE : null;
        Map<String, Object> result = comboTool.recommend(people, budget, spicy, "");
        if (result == null || !(result.get("items") instanceof List) || ((List<?>) result.get("items")).isEmpty()) {
            return null;
        }
        Map<String, Object> combo = new LinkedHashMap<>();
        combo.put("products", result.get("items"));
        combo.put("answer", result.get("answer"));
        return combo;
    }

    /**
     * 关键槽位缺失时先澄清，避免“帮我取消”直接猜最近订单。
     * 只处理取消/退款/订单明细；带明确订单号、最近/这笔等指代时不追问。
     */
    private String clarifyQuestion(String message, boolean orderDetailIntent, boolean orderIntent,
                                   boolean afterSaleIntent, Map<String, Object> order, boolean lastOrderContext) {
        if (message == null || message.trim().isEmpty()) {
            return null;
        }
        boolean hasOrderNo = message.matches(".*(订单|单号|#)\\s*\\d{3,}.*");
        boolean hasReference = message.contains("最近") || message.contains("上一笔") || message.contains("这笔")
                || message.contains("这单") || message.contains("刚才") || message.contains("上面");
        boolean refundFaq = message.contains("多久") || message.contains("几天") || message.contains("到账")
                || message.contains("规则") || message.contains("时效");
        boolean cancelOnly = message.contains("取消") && !message.contains("取消退款") && !refundFaq;
        String recent = order == null ? "" : ("最近一笔是 " + order.get("number") + "，状态 "
                + order.get("status") + "。");
        if (cancelOnly && !hasOrderNo && !hasReference && !lastOrderContext) {
            return "你想取消哪一笔订单？" + recent + "可以直接回复订单号，我再帮你确认能不能取消。";
        }
        if (orderDetailIntent && !hasOrderNo && !lastOrderContext && !hasReference) {
            return "你想看哪一笔订单的菜品？" + recent + "回复订单号或说“最近一笔”，我再查明细。";
        }
        return null;
    }

    private boolean isFaqIntent(String message) {
        String[] keywords = {"配送费", "配送范围", "配送时间", "营业时间", "发票", "团购券",
                "优惠券", "支付方式", "退款规则", "怎么用"};
        for (String keyword : keywords) {
            if (message.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String ragAnswer(List<AiKnowledgeChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return "这个问题我暂时没找到明确依据，不敢乱答。你可以换个问法，或回复“转人工”，我帮你登记。";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(2, chunks.size()); i++) {
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append(cleanFaq(chunks.get(i).getContent()));
        }
        String answer = sb.toString().trim();
        if (!com.sky.ai.rag.CitationValidator.supports(answer, chunks)) {
            return "我查到了相关资料，但没能确认这些资料足以回答你的问题，先不硬答。你可以换个问法，或回复“转人工”登记。";
        }
        return answer;
    }

    private String cleanFaq(String content) {
        if (content == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : content.replace("\r", "").split("\n")) {
            String text = line.trim();
            if (text.isEmpty() || text.startsWith("## ")) {
                continue;
            }
            if (text.startsWith("答：")) {
                text = text.substring(2);
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(text);
        }
        return sb.toString().trim();
    }

    private boolean hasTool(List<Map<String, Object>> traces, String name) {
        for (Map<String, Object> trace : traces) {
            if (trace == null) {
                continue;
            }
            Object toolName = trace.get("name");
            if (toolName == null) {
                toolName = trace.get("tool");
            }
            if (name.equals(String.valueOf(toolName))) {
                return true;
            }
        }
        return false;
    }

    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        // 粗略估算：中文约 1.5 字/token，英文约 4 字符/token；仅用于观测趋势，不用于计费。
        return Math.max(1, (int) Math.ceil(text.length() / 1.5d));
    }

    private boolean isHandoffIntent(String message) {
        if (message.contains("退款") && !message.contains("多久") && !message.contains("几天")
                && !message.contains("到账") && !message.contains("时效") && !message.contains("规则")
                && !message.contains("团购券") && !message.contains("券")) {
            return true;
        }
        String[] keywords = {"投诉", "售后", "少送", "撒漏", "吃坏", "拉肚子", "不舒服",
                "异物", "异味", "食品安全", "赔偿", "吃出"};
        for (String keyword : keywords) {
            if (message.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private String localAnswer(String message, List<AiKnowledgeChunk> chunks, List<Map<String, Object>> products) {
        if (!products.isEmpty() && (message.contains("推荐") || message.contains("招牌")
                || message.contains("吃什么") || message.contains("菜"))) {
            return menuAnswer(products);
        }
        if (!chunks.isEmpty()) {
            AiKnowledgeChunk first = chunks.get(0);
            return "关于「" + first.getTitle() + "」：" + first.getContent();
        }
        if (products.isEmpty()) {
            return "我可以帮你推荐菜品、查购物车、查订单，也可以回答配送/退款/团购券问题。";
        }
        return menuAnswer(products);
    }

    private String menuAnswer(List<Map<String, Object>> products) {
        StringBuilder sb = new StringBuilder("给你挑了几样：");
        for (int i = 0; i < products.size(); i++) {
            Map<String, Object> p = products.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append(p.get("name")).append(" ¥").append(p.get("price"));
        }
        sb.append("。可以直接点“加入购物车”，或告诉我人数、预算和口味，我继续配。");
        return sb.toString();
    }

    private String cartAnswer(List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) {
            return "购物车还是空的，先去首页或菜单挑点吃的吧。";
        }
        BigDecimal total = BigDecimal.ZERO;
        StringBuilder sb = new StringBuilder("购物车里现在有：");
        for (Map<String, Object> item : items) {
            int number = ((Number) item.get("number")).intValue();
            BigDecimal amount = money(item.get("amount"));
            total = total.add(amount.multiply(BigDecimal.valueOf(number)));
            sb.append(item.get("name")).append(" ×").append(number).append("；");
        }
        sb.append("合计 ¥").append(total.setScale(2, BigDecimal.ROUND_HALF_UP)).append("。");
        return sb.toString();
    }

    /**
     * 从用户话里抽取结构化槽位，补足“只存 10 条文本”的记忆不足。
     */
    private void saveSlots(Long conversationId, String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        try {
            java.util.regex.Matcher people = java.util.regex.Pattern.compile("(\\d+)\\s*人").matcher(message);
            if (people.find()) {
                aiMapper.saveSlot(conversationId, "people", people.group(1));
            }
            java.util.regex.Matcher budget = java.util.regex.Pattern
                    .compile("(?:预算|人均|大概|不超过|控制在)?\\s*(\\d+)\\s*(?:元|块)").matcher(message);
            if (budget.find()) {
                aiMapper.saveSlot(conversationId, "budget", budget.group(1));
            }
            if (message.contains("不吃辣") || message.contains("不要辣") || message.contains("不辣")) {
                aiMapper.saveSlot(conversationId, "spicy", "不辣");
            } else if (message.contains("吃辣") || message.contains("辣一点")) {
                aiMapper.saveSlot(conversationId, "spicy", "吃辣");
            }
            java.util.regex.Matcher orderNo = java.util.regex.Pattern
                    .compile("(?:订单|单号|#)\\s*(\\d{6,})").matcher(message);
            if (orderNo.find()) {
                aiMapper.saveSlot(conversationId, "orderNo", orderNo.group(1));
            }
        } catch (Exception e) {
            log.warn("保存会话槽位失败: {}", e.getMessage());
        }
    }

    private String slotAnswer(Long conversationId, String message) {
        boolean askPeople = message.contains("几个人") || message.contains("多少人");
        boolean askBudget = message.contains("预算") || message.contains("多少钱");
        boolean askSpicy = (message.contains("辣") || message.contains("口味") || message.contains("忌口")
                || message.contains("不吃")) && (message.contains("刚才") || message.contains("我说")
                || message.contains("忌口") || message.contains("不吃"));
        if (!askPeople && !askBudget && !askSpicy) {
            return null;
        }
        try {
            java.util.Map<String, String> slots = new java.util.HashMap<>();
            for (java.util.Map<String, Object> row : aiMapper.listSlots(conversationId)) {
                slots.put(String.valueOf(row.get("slotKey")), String.valueOf(row.get("slotValue")));
            }
            if (askPeople && slots.containsKey("people")) {
                return "你刚才说的是 " + slots.get("people") + " 人。";
            }
            if (askBudget && slots.containsKey("budget")) {
                return "你刚才说的预算是 " + slots.get("budget") + " 元。";
            }
            if (askSpicy && slots.containsKey("spicy")) {
                return "你刚才说的是「" + slots.get("spicy") + "」。";
            }
        } catch (Exception e) {
            log.warn("读取会话槽位失败: {}", e.getMessage());
        }
        return null;
    }

    private String followUpAnswerFromDb(Long conversationId, String message) {
        if (!message.contains("几个人") && !message.contains("多少人")
                && !message.contains("预算") && !message.contains("多少钱")
                && !((message.contains("辣") || message.contains("口味") || message.contains("忌口") || message.contains("不吃"))
                    && (message.contains("刚才") || message.contains("我说") || message.contains("忌口") || message.contains("不吃")))) {
            return null;
        }
        String slot = slotAnswer(conversationId, message);
        if (slot != null) {
            return slot;
        }
        java.util.List<AiMessage> db = aiMapper.listMessages(conversationId);
        String ans = followUpAnswer(message, db);
        log.info("followUpFromDb cid={} size={} ans={}", conversationId, db.size(), ans);
        return ans;
    }

    private String followUpAnswer(String message, java.util.List<AiMessage> history) {
        boolean askPeople = message.contains("几个人") || message.contains("多少人");
        boolean askBudget = message.contains("预算") || message.contains("多少钱");
        if (!askPeople && !askBudget) {
            return null;
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            AiMessage m = history.get(i);
            if (!"user".equals(m.getRole()) || m.getContent() == null) {
                continue;
            }
            if (askPeople) {
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("(\\d+)\\s*人").matcher(m.getContent());
                if (matcher.find()) {
                    return "你刚才说的是 " + matcher.group(1) + " 人。";
                }
            }
            if (askBudget) {
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("(\\d+)\\s*(?:元|块)").matcher(m.getContent());
                if (matcher.find()) {
                    return "你刚才说的预算是 " + matcher.group(1) + " 元。";
                }
            }
        }
        return null;
    }

    private List<AiMessage> memoryHistory(Long conversationId) {
        List<AiMessage> list = new ArrayList<>();
        try {
            List<org.springframework.ai.chat.messages.Message> messages =
                    chatMemory.get(String.valueOf(conversationId));
            if (messages == null) {
                return list;
            }
            for (org.springframework.ai.chat.messages.Message m : messages) {
                String role = m.getMessageType() == null ? "user" : m.getMessageType().getValue().toLowerCase();
                list.add(AiMessage.builder()
                        .role(role)
                        .content(m.getText() == null ? "" : m.getText())
                        .createdAt(LocalDateTime.now())
                        .build());
            }
        } catch (Exception e) {
            log.warn("读取 ChatMemory 失败: {}", e.getMessage());
        }
        return list;
    }

    private List<Map<String, Object>> toHistoryMaps(List<AiMessage> history) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (history == null) {
            return list;
        }
        int start = Math.max(0, history.size() - 6);
        for (int i = start; i < history.size(); i++) {
            AiMessage item = history.get(i);
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("role", item.getRole());
            map.put("content", item.getContent());
            list.add(map);
        }
        return list;
    }

    private String orderAnswer(Map<String, Object> order) {
        if (order == null) {
            return "还没有查到你的订单，先下单再来问我吧。";
        }
        int status = order.get("status") == null ? 0 : ((Number) order.get("status")).intValue();
        String[] names = {"", "待付款", "待接单", "已接单", "派送中", "已完成", "已取消"};
        String statusName = status >= 1 && status < names.length ? names[status] : "处理中";
        return "最近一笔订单 " + order.get("number") + " 当前状态：" + statusName
                + "，金额 ¥" + money(order.get("amount")).setScale(2, BigDecimal.ROUND_HALF_UP)
                + "。需要我帮你看菜品或申请售后吗？";
    }

    private String orderItemsFallback(Map<String, Object> order, List<Map<String, Object>> items) {
        if (order == null) {
            return "还没有查到你的订单，先下单再来问我吧。";
        }
        String itemText = items == null || items.isEmpty() ? "暂无明细"
                : items.stream().map(i -> i.get("name") + "×" + i.get("number"))
                .reduce((a, b) -> a + "、" + b).orElse("暂无明细");
        return "订单 " + order.get("number") + " 里有：" + itemText
                + "，合计 ¥" + money(order.get("amount")).setScale(2, java.math.RoundingMode.HALF_UP) + "。";
    }

    private boolean containsAnyItem(String text, List<Map<String, Object>> items) {
        if (text == null || items == null || items.isEmpty()) {
            return false;
        }
        for (Map<String, Object> item : items) {
            Object name = item.get("name");
            if (name != null && text.contains(String.valueOf(name))) {
                return true;
            }
        }
        return false;
    }

    private String orderDetailAnswer(Map<String, Object> order, List<Map<String, Object>> items,
                                     List<AiMessage> history, String question) {
        if (order == null) {
            return "还没有查到你的订单，先下单再来问我吧。";
        }
        StringBuilder facts = new StringBuilder();
        facts.append("订单号：").append(order.get("number")).append("；金额：¥")
                .append(money(order.get("amount")).setScale(2, java.math.RoundingMode.HALF_UP)).append("；状态：")
                .append(orderAnswer(order).replace("最近一笔订单 " + order.get("number") + " 当前状态：", "").split("，")[0]);
        if (items == null || items.isEmpty()) {
            facts.append("；订单菜品：无明细");
        } else {
            facts.append("；订单菜品：");
            for (Map<String, Object> item : items) {
                facts.append(item.get("name")).append("×").append(item.get("number"))
                        .append("（¥").append(item.get("amount")).append("）；");
            }
        }
        String fallback = orderItemsFallback(order, items);
        if (llmClient.enabled()) {
            StringBuilder context = new StringBuilder();
            int start = Math.max(0, history.size() - 4);
            for (int i = start; i < history.size(); i++) {
                AiMessage m = history.get(i);
                context.append("assistant".equals(m.getRole()) ? "助手：" : "用户：")
                        .append(m.getContent() == null ? "" : m.getContent()).append("\n");
            }
            String prompt = "最近对话：\n" + context + "\n当前问题：" + question + "\n订单数据：" + facts
                    + "\n请直接回答用户问的订单菜品，不要重复问是否需要看菜品，不要编造；用简洁中文，不要表格。";
            String text = llmClient.chat("你是真香外卖的 AI 管家，只依据给出的订单数据回答，语气自然。", prompt);
            if (text != null && !text.trim().isEmpty() && containsAnyItem(text, items)) {
                return text.trim();
            }
        }
        return fallback;
    }

    private Map<String, Object> cartSummary(List<Map<String, Object>> items) {
        Map<String, Object> summary = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        if (items != null) {
            for (Map<String, Object> item : items) {
                int number = item.get("number") == null ? 0 : ((Number) item.get("number")).intValue();
                count += number;
                total = total.add(money(item.get("amount")).multiply(BigDecimal.valueOf(number)));
            }
        }
        summary.put("count", count);
        summary.put("total", total.setScale(2, BigDecimal.ROUND_HALF_UP));
        summary.put("items", items == null ? new ArrayList<>() : items);
        return summary;
    }

    private BigDecimal money(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private String systemPrompt() {
        return "你是真香外卖的 AI 管家，语气简洁、友好。"
                + "只能依据提供的菜单、订单、知识库回答；价格和库存必须以工具数据为准；"
                + "不要编造优惠、配送时间或订单状态；不确定时建议用户转人工。";
    }

    private String buildPrompt(String message, List<AiKnowledgeChunk> chunks,
                               List<Map<String, Object>> products,
                               List<Map<String, Object>> cart, Map<String, Object> order) {
        StringBuilder sb = new StringBuilder("用户问题：").append(message).append("\n");
        if (!chunks.isEmpty()) {
            sb.append("知识库：\n");
            for (AiKnowledgeChunk chunk : chunks) {
                sb.append("- ").append(chunk.getTitle()).append("：").append(chunk.getContent()).append("\n");
            }
        }
        if (!products.isEmpty()) {
            sb.append("可推荐菜品：\n");
            for (Map<String, Object> p : products) {
                sb.append("- ").append(p.get("name")).append(" ¥").append(p.get("price"))
                        .append(" ").append(Objects.toString(p.get("description"), "")).append("\n");
            }
        }
        if (cart != null && !cart.isEmpty()) {
            sb.append("购物车共 ").append(cart.size()).append(" 种商品。\n");
        }
        if (order != null) {
            sb.append("最近订单：").append(order.get("number")).append("，状态 ").append(order.get("status")).append("。\n");
        }
        sb.append("请用中文回答，150 字以内；不要输出 Markdown 表格。");
        return sb.toString();
    }

    private String summary(String tool, Map<String, Object> result) {
        return "{\"tool\":\"" + tool + "\",\"answerLength\":" + Objects.toString(result.get("answer"), "").length() + "}";
    }

    private String summary(String tool, Object result) {
        String text;
        try {
            text = objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            text = String.valueOf(result);
        }
        if (text == null) {
            text = "";
        }
        if (text.length() > 800) {
            text = text.substring(0, 800);
        }
        return tool + " | " + text;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }
}
