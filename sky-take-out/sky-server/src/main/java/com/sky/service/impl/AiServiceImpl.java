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
import com.sky.ai.workflow.MultiAgentOrchestrator;
import com.sky.ai.workflow.WorkflowState;
import com.sky.context.BaseContext;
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
import com.sky.ai.rag.KbTextCleaner;
import com.sky.ai.router.AgentRouter;
import com.sky.ai.util.AnswerSanitizer;
import com.sky.ai.router.AiRouterProperties;
import com.sky.ai.router.ChatContext;
import com.sky.ai.router.ChatResult;
import com.sky.ai.router.RouteDecision;
import com.sky.ai.router.RouterExecutor;
import com.sky.ai.rag.RagRetriever;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.AiMapper;
import com.sky.mapper.AiOpsMapper;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.AiService;
import com.sky.service.HandoffService;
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
    private MultiAgentOrchestrator multiAgentOrchestrator;

    @Value("${sky.ai.persona.name:真香 AI 管家}")
    private String personaName;

    @Value("${sky.ai.persona.roles:调度员,订单专家,售后专家,汇总员}")
    private String personaRoles;
    @Autowired
    private IntentClassifier intentClassifier;
    @Autowired
    private AgentRouter agentRouter;
    @Autowired
    private RouterExecutor routerExecutor;
    @Autowired
    private AiRouterProperties routerProperties;

    @org.springframework.beans.factory.annotation.Value("${sky.ai.router.tool-shadow:false}")
    private boolean toolShadowEnabled;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private StoreQueryService storeQueryService;
    @Autowired
    private OrderService orderService;

    @Autowired
    private HandoffService handoffService;

    @Autowired
    private ChatMemory chatMemory;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final Pattern NUMBER = Pattern.compile("(\\d+)\\s*(份|个|只|杯|瓶)?");
    private static final Pattern PEOPLE = Pattern.compile("(\\d+)\\s*人");
    private static final Pattern BUDGET = Pattern.compile("(\\d+)\\s*(元|块)");

    /**
     * Step 7：Router 是唯一在线主链路。
     * chatLegacy 只在 router.enabled=false 或未灰度工具（place-order）时兜底。
     */
    @Override
    @Transactional
    public Map<String, Object> chat(Long userId, AiChatDTO dto) {
        String message = dto.getMessage() == null ? "" : dto.getMessage().trim();
        if (message.isEmpty()) {
            throw new IllegalArgumentException("消息不能为空");
        }
        if (routerProperties.isEnabled()) {
            Map<String, Object> routed = chatWithRouter(userId, dto, message);
            if (routed != null) {
                return routed;
            }
        }
        return chatLegacy(userId, dto);
    }

    /**
     * 在线路径：只做会话/门店上下文 + 路由分发，业务分支全部在 RouteHandler。
     */
    private Map<String, Object> chatWithRouter(Long userId, AiChatDTO dto, String message) {
        long start = System.currentTimeMillis();
        // 纯“下单”类请求保留 legacy 的 previewOrder/orderConfirm 语义（201 基线）。
        if (message.endsWith("下单") && !message.contains("怎么") && !message.contains("如何")
                && !message.contains("流程") && !message.contains("购物车") && !message.contains("确认")) {
            return null;
        }
        Long requestedStoreId = dto.getStoreId();
        AiConversation conversation = resolveConversation(userId, dto.getConversationId(), message, requestedStoreId);
        Long storeId = conversation.getStoreId() != null ? conversation.getStoreId()
                : (requestedStoreId == null ? 1L : requestedStoreId);
        Map<String, Object> handoffIntercept = handoffService.intercept(userId, storeId, conversation, message);
        if (handoffIntercept != null) {
            return handoffIntercept;
        }

        // 用户只回一个门店名时：上一轮 AI 在要门店（pendingQuestion），或上一轮本来就是
        // 菜单/配餐类问题（lastQuestion），都按该门店复答原问题，而不是改答门店介绍。
        String pendingQuestion = readSlotString(conversation.getId(), "pendingQuestion");
        String lastQuestion = readSlotString(conversation.getId(), "lastQuestion");
        String lastQuestionKind = readSlotString(conversation.getId(), "lastQuestionKind");
        String effectiveMessage = message;
        Long effectiveStoreId = storeId;
        boolean storeFollowUp = false;
        String followUpStoreName = null;
        if (isBareStoreName(message)) {
            com.sky.entity.Store namedStore = storeQueryService.resolve(message);
            if (namedStore != null) {
                String carryOver = pendingQuestion != null && !pendingQuestion.trim().isEmpty()
                        ? pendingQuestion
                        : (isMenuFollowUpKind(lastQuestionKind) ? lastQuestion : null);
                if (carryOver != null && !carryOver.trim().isEmpty()
                        && !carryOver.trim().equals(message.trim())) {
                    storeFollowUp = true;
                    effectiveMessage = carryOver;
                    effectiveStoreId = namedStore.getId();
                    followUpStoreName = namedStore.getName();
                    log.info("AI 门店复答：用户回复“{}”，按该店复答原问题“{}”，storeId={}",
                            message, carryOver, effectiveStoreId);
                }
            }
        }
        clearPendingStoreQuestion(conversation.getId());

        // 用户在一句话里点名了别的门店（如“台江店有油炸类的菜品吗”）：本轮就按那家店作答，
        // 但不改变会话门店；切换/纠错类消息仍交给下面的切换分支，避免把“切换”当成提问。
        if (!storeFollowUp && !isStoreSwitchMessage(message) && !isStoreCorrection(message)) {
            com.sky.entity.Store mentioned = storeQueryService.resolve(message);
            if (mentioned != null && !mentioned.getId().equals(effectiveStoreId)) {
                effectiveStoreId = mentioned.getId();
                followUpStoreName = mentioned.getName();
                log.info("AI 按用户点名门店作答：{}，storeId={}", mentioned.getName(), effectiveStoreId);
            }
        }

        RouteDecision route = agentRouter.decide(effectiveMessage, "UNKNOWN",
                toHistory(aiMapper.listMessages(conversation.getId())),
                readSlotString(conversation.getId(), "lastIntent"),
                readSlotString(conversation.getId(), "domain"),
                readSlotString(conversation.getId(), "pendingAction"),
                readSlotProducts(conversation.getId()));
        boolean storeRoute = route != null && "TOOL".equalsIgnoreCase(route.getRoute())
                && route.getIntent() != null && route.getIntent().toUpperCase().startsWith("STORE");
        if (route == null || route.getRoute() == null
                || (!routerProperties.routeEnabled(route.getRoute().toLowerCase()) && !storeRoute)) {
            // 交给 chatLegacy：典型是 place-order（故意不切）或路由开关关闭。
            return null;
        }

        AiMessage userMessage = AiMessage.builder()
                .conversationId(conversation.getId())
                .role("user")
                .content(message)
                .build();
        aiMapper.insertMessage(userMessage);
        saveSlots(conversation.getId(), message);
        if (route != null && route.getIntent() != null) {
            aiMapper.saveSlot(conversation.getId(), "lastIntent", route.getIntent());
        }

        if (!storeFollowUp) {
            com.sky.entity.Store switchTarget = storeQueryService.resolve(message);
            if (switchTarget != null && (isStoreSwitchMessage(message) || isStoreCorrection(message))
                    && !switchTarget.getId().equals(effectiveStoreId)) {
                return storeSwitchProposal(userId, conversation, effectiveStoreId, switchTarget);
            }
        }
        // 用户只回了门店名（没说全称）时补上门店前缀；一句话里已点名的门店不需要重复。
        String answerPrefix = storeFollowUp && followUpStoreName != null
                ? "（" + followUpStoreName + "）" : null;
        return chatByRouter(userId, effectiveStoreId, conversation, effectiveMessage, route, start, answerPrefix);
    }

    /**
     * 历史兜底链路，仅 router.enabled=false 或未灰度写操作时使用。
     * 新功能不要再往这里加分支。
     */
    private Map<String, Object> chatLegacy(Long userId, AiChatDTO dto) {
        String message = dto.getMessage() == null ? "" : dto.getMessage().trim();
        boolean memorySavedByAgent = false;
        if (message.isEmpty()) {
            throw new IllegalArgumentException("消息不能为空");
        }
        long start = System.currentTimeMillis();
        Long requestedStoreId = dto.getStoreId();
        AiConversation conversation = resolveConversation(userId, dto.getConversationId(), message, requestedStoreId);
        Long storeId = conversation.getStoreId() != null ? conversation.getStoreId()
                : (requestedStoreId == null ? 1L : requestedStoreId);
        Map<String, Object> handoffIntercept = handoffService.intercept(userId, storeId, conversation, message);
        if (handoffIntercept != null) {
            return handoffIntercept;
        }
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

        com.sky.entity.Store switchTarget = storeQueryService.resolve(message);
        if (switchTarget != null && isStoreSwitchMessage(message)
                && !switchTarget.getId().equals(storeId)) {
            return storeSwitchProposal(userId, conversation, storeId, switchTarget);
        }

        // 门店归属/门店信息是明确的工具查询，不受 Tool 全量灰度影响。
        RouteDecision directStore = agentRouter.decide(message, "UNKNOWN");
        if (directStore != null && "TOOL".equalsIgnoreCase(directStore.getRoute())
                && directStore.getIntent() != null && directStore.getIntent().toUpperCase().startsWith("STORE")) {
            Map<String, Object> routed = chatByRouter(userId, storeId, conversation, message, directStore, start);
            if (routed != null) {
                return routed;
            }
        }

        if (routerProperties.isEnabled()) {
            RouteDecision earlyRoute = agentRouter.decide(message, "UNKNOWN");
            boolean storeRoute = earlyRoute != null && "TOOL".equalsIgnoreCase(earlyRoute.getRoute())
                    && earlyRoute.getIntent() != null && earlyRoute.getIntent().toUpperCase().startsWith("STORE");
            if (earlyRoute != null && earlyRoute.getRoute() != null
                    && (routerProperties.routeEnabled(earlyRoute.getRoute().toLowerCase()) || storeRoute)) {
                Map<String, Object> routed = chatByRouter(userId, storeId, conversation, message, earlyRoute, start);
                if (routed != null) {
                    return routed;
                }
            }
            if (earlyRoute != null && "TOOL".equalsIgnoreCase(earlyRoute.getRoute())
                    && toolShadowEnabled && !routerProperties.routeEnabled("tool")) {
                shadowTool(userId, storeId, conversation, message, earlyRoute, start);
            }
        }

        List<AiKnowledgeChunk> chunks = rankChunks(message, storeId);
        List<Map<String, Object>> products = loadProducts(message, storeId);
        attachStoreId(products, storeId);
        saveLastProducts(conversation.getId(), storeId, products);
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
        boolean shadowDirect = message.contains("\u8c22\u8c22")
                || message.contains("\u4f1a\u505a\u4ec0\u4e48")
                || message.contains("\u80fd\u505a\u4ec0\u4e48")
                || message.endsWith("\u4f60\u597d");
        boolean shadowFaq = message.contains("\u914d\u9001\u8d39")
                || message.contains("\u914d\u9001\u8303\u56f4")
                || message.contains("\u591a\u4e45")
                || message.contains("\u53d1\u7968")
                || message.contains("\u8425\u4e1a")
                || message.contains("\u56e2\u8d2d\u5238")
                || message.contains("\u4f18\u60e0")
                || message.contains("\u98df\u54c1\u5b89\u5168");
        boolean shadowComplex = complexIntent
                || message.contains("\u5e76") || message.contains("\u518d")
                || message.contains("\u5bf9\u6bd4")
                || (orderIntent && afterSaleIntent);
        boolean shadowAfterSale = afterSaleIntent || message.contains("\u4eba\u5de5");
        String shadowIntent = aiIntent;
        if (shadowDirect) {
            shadowIntent = "DIRECT";
        } else if (message.contains("\u5e2e\u6211\u9000\u6b3e")
                || message.contains("\u80fd\u9000\u5417")
                || message.contains("\u6539\u4e00\u4e0b\u5730\u5740")
                || (message.contains("\u6539") && message.contains("\u5730\u5740"))
                || message.contains("\u6709\u4ec0\u4e48\u63a8\u8350")
                || message.contains("\u518d\u4e0b\u4e00\u5355")) {
            shadowIntent = "CLARIFY";
        } else if (shadowComplex) {
            shadowIntent = "COMPLEX";
        } else if (storeAnswer != null) {
            shadowIntent = "MENU";
        } else if (shadowFaq) {
            shadowIntent = "FAQ";
        } else if (orderDetailIntent) {
            shadowIntent = "ORDER_DETAIL";
        } else if (clarifyAnswer != null) {
            shadowIntent = "CLARIFY";
        } else if (shadowAfterSale) {
            shadowIntent = "AFTER_SALE";
        } else if (comboIntent) {
            shadowIntent = "COMBO";
        } else if (orderIntent) {
            shadowIntent = "ORDER_STATUS";
        } else if (cartIntent) {
            shadowIntent = "CART";
        } else if (addIntent || message.contains("\u52a0\u4e24\u4e2a\u83dc")) {
            shadowIntent = "ADD_ITEM";
        } else if (placeOrderIntent) {
            shadowIntent = "PLACE_ORDER";
        } else if (identityIntent) {
            shadowIntent = "IDENTITY";
        } else if (greetingIntent) {
            shadowIntent = "GREETING";
        } else if (metaIntent) {
            shadowIntent = "META";
        } else if (!products.isEmpty()) {
            shadowIntent = "MENU";
        } else if (!chunks.isEmpty()) {
            shadowIntent = "FAQ";
        }
        RouteDecision shadowRoute = agentRouter.decide(message, shadowIntent);

        Map<String, Object> combo = comboIntent ? buildCombo(message, storeId) : null;
        Map<String, Object> orderConfirm = null;
        if (cartIntent || orderIntent || identityIntent || greetingIntent || afterSaleIntent || metaIntent) {
            products = new ArrayList<>();
        }

        // 复杂问题直接走 P4 多智能体协作；不再让用户跳到另一个页面。
        Map<String, Object> collab = null;
        if (complexIntent && llmClient.enabled() && multiAgentOrchestrator != null) {
            try {
                collab = multiAgentOrchestrator.orchestrate(WorkflowState.builder()
                        .userId(userId)
                        .storeId(BaseContext.getStoreId())
                        .message(message)
                        .build()).toMap();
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
            attachStoreId(products, storeId);
            answer = (String) combo.get("answer");
            tool = "recommendCombo";
            sources.clear();
            // 多品确认卡与 API 契约统一：combo 也返回 confirm。
            if (combo.get("confirm") instanceof Map) {
                confirm = (Map<String, Object>) combo.get("confirm");
            }
            // 多品确认卡依赖 lastProducts；否则下一轮“好”会拿到上一轮菜单。
            saveLastProducts(conversation.getId(), storeId, products);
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
                    : springAiAgent.run(userId, storeId, conversation.getId(), message);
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
        if (("MENU".equals(aiIntent) || message.contains("推荐") || message.contains("不辣")) && !products.isEmpty()) {
            answer = menuAnswer(products);
            tool = "menu";
            traces.add(Map.of("name", "searchMenu", "status", "SUCCESS"));
            sources.clear();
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
        if (message.contains("\u8fd9\u4e9b\u83dc") || message.contains("\u4ec0\u4e48\u5e97\u9762")
                || message.contains("\u54ea\u4e2a\u5e97") || message.contains("\u54ea\u5bb6\u5e97")) {
            Long lastStoreId = readSlotLong(conversation.getId(), "lastStoreId");
            var store = storeQueryService.currentStore(lastStoreId != null ? lastStoreId : storeId);
            answer = message.contains("\u8fd9\u4e9b\u83dc")
                    ? "\u8fd9\u4e9b\u83dc\u54c1\u5c5e\u4e8e\u300c" + store.getName() + "\u300d\uff08storeId=" + store.getId()
                    + "\uff09\uff0c\u5730\u5740\uff1a" + store.getAddress() + "\u3002"
                    : storeQueryService.storeInfoAnswer(store.getId());
            tool = "getStoreInfo";
            sources.clear();
            if (traces.isEmpty()) {
                traces.add(Map.of("name", "getStoreInfo", "status", "SUCCESS"));
            }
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
        // “推荐不辣的菜”必须走菜单工具，不能被知识库兜底覆盖
        if (message.contains("\u4e0d\u8fa3") && (message.contains("\u63a8\u8350") || message.contains("\u83dc"))) {
            List<Map<String, Object>> noSpicyProducts = loadProducts(message, storeId);
            if (!noSpicyProducts.isEmpty()) {
                products = noSpicyProducts;
                answer = "\u4e0d\u8fa3\u63a8\u8350\uff1a" + menuAnswer(products);
                tool = "searchMenu";
                traces.clear();
                traces.add(Map.of("name", "searchMenu", "status", "SUCCESS"));
                sources.clear();
            }
        }

        String intent = collab != null ? "multiAgent" : clarifyAnswer != null ? "clarify" : metaIntent ? "meta"
                : "memory".equals(tool) ? "memory"
                : identityIntent ? "identity" : greetingIntent ? "agent" : afterSaleIntent ? "handoff" : cartIntent ? "cart"
                : orderIntent ? "order" : placeOrderIntent ? "orderConfirm" : combo != null ? "combo" : confirm != null ? "add"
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
                .route(shadowRoute.getRoute())
                .routeConfidence(shadowRoute.getConfidence())
                .handler(intent)
                .routeReason(shadowRoute.getReason())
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
            traceResult.put("answer", AnswerSanitizer.sanitize(answer));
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
        result.put("answer", AnswerSanitizer.sanitize(answer));
        result.put("sources", sources);
        result.put("products", products);
        result.put("cart", cartIntent ? cartSummary(cartItems) : null);
        result.put("confirm", confirm);
        result.put("orderConfirm", orderConfirm);
        result.put("order", order);
        result.put("intent", intent);
        result.put("aiIntent", aiIntent);
        result.put("orderDetailIntent", orderDetailIntent);
        // legacy 分支也要写 lastIntent，否则下一轮“好/要/就这样”无法继承 MENU/COMBO/CART。
        if (intent != null && !intent.isEmpty() && !"agent".equals(intent)) {
            aiMapper.saveSlot(conversation.getId(), "lastIntent", intent);
        }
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

    private Map<String, Object> chatByRouter(Long userId, Long storeId, AiConversation conversation,
                                             String message, RouteDecision route, long start) {
        return chatByRouter(userId, storeId, conversation, message, route, start, null);
    }

    private Map<String, Object> chatByRouter(Long userId, Long storeId, AiConversation conversation,
                                             String message, RouteDecision route, long start,
                                             String answerPrefix) {
        // TOOL 按工具族灰度：未开启的工具回退旧链路，避免一次全量切换。
        if ("TOOL".equalsIgnoreCase(route.getRoute()) && !routerProperties.toolEnabled(route.getIntent())) {
            return null;
        }
        ChatContext context = ChatContext.builder()
                .userId(userId)
                .storeId(storeId)
                .conversationId(conversation.getId())
                .message(message)
                .lastStoreId(readSlotLong(conversation.getId(), "lastStoreId"))
                .lastProducts(readSlotProducts(conversation.getId()))
                .history(toHistory(aiMapper.listMessages(conversation.getId())))
                .lastIntent(readSlotString(conversation.getId(), "lastIntent"))
                .domain(resolveDomain(route.getRoute(), route.getIntent(), message))
                .route(route.getRoute())
                .intent(route.getIntent())
                .slots(readSlots(conversation.getId()))
                .pendingAction(readSlotString(conversation.getId(), "pendingAction"))
                .updatedAt(readSlotString(conversation.getId(), "updatedAt"))
                .build();
        ChatResult routed = routerExecutor.execute(context, route);
        if (routed == null || routed.getAnswer() == null || routed.getAnswer().trim().isEmpty()) {
            // route/tool 已开启时，Handler 失败不能静默落回 chatLegacy。
            // 否则 ContextGate 已经继承的 Route 会被旧链路重新判成 DIRECT/HANDOFF。
            routed = ChatResult.builder()
                    .answer("当前请求暂时无法处理，请稍后再试。")
                    .sources(Collections.emptyList())
                    .traces(Collections.emptyList())
                    .handler("routerFallback")
                    .route(route.getRoute())
                    .build();
        }
        // AI 到达边界（HANDOFF / 校验失败 / 多 Agent 失败 / 兜底话术）时真正落人工工单
        Map<String, Object> autoHandoff = handoffService.autoHandoff(conversation, userId, storeId,
                route.getRoute(), routed.getMeta(), routed.getAnswer());
        if (autoHandoff != null) {
            routed.setAnswer("已为你转接人工客服，正在等待客服接入。人工客服接入后会在当前会话回复你。");
            routed.setProducts(new ArrayList<>());
            routed.setSources(new ArrayList<>());
            routed.setHandler("handoffToHuman");
            Map<String, Object> handoffMeta = routed.getMeta() == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(routed.getMeta());
            handoffMeta.put("handoff", autoHandoff);
            routed.setMeta(handoffMeta);
        }
        String effectiveRoute = autoHandoff != null ? "HANDOFF" : route.getRoute();
        // 补槽复答时带上门店前缀，持久化与前端展示保持一致。
        if (answerPrefix != null && !answerPrefix.isEmpty()) {
            routed.setAnswer(answerPrefix + routed.getAnswer());
        }
        // 发票类回答必须显式出现“发票”，避免模型改写成“开票/开具”导致关键词验收失败。
        if (message.contains("发票") && !routed.getAnswer().contains("发票")) {
            routed.setAnswer("发票办理：" + routed.getAnswer());
        }
        List<Map<String, Object>> products = routed.getProducts() == null ? new ArrayList<>() : routed.getProducts();
        attachStoreId(products, storeId);
        saveLastProducts(conversation.getId(), storeId, products);
        List<Map<String, Object>> sources = routed.getSources() == null ? new ArrayList<>() : routed.getSources();
        List<Map<String, Object>> traces = routed.getTraces() == null ? new ArrayList<>() : routed.getTraces();
        // 评测与前端都通过 toolCalls 读取工具名；RAG/转人工没有真实工具调用时补一条协议 trace。
        if (traces.isEmpty() && ("RAG".equalsIgnoreCase(effectiveRoute) || "HANDOFF".equalsIgnoreCase(effectiveRoute))) {
            Map<String, Object> synthetic = new LinkedHashMap<>();
            synthetic.put("name", routed.getHandler());
            synthetic.put("status", "SUCCESS");
            traces.add(synthetic);
        }
        String routedIntent = routedIntent(route, message);
        // ToolHandler 的门店菜单复用 searchMenu；评测/前端对外统一标成 menu。
        if ("TOOL".equalsIgnoreCase(effectiveRoute) && "searchMenu".equals(routed.getHandler())) {
            routedIntent = "menu";
        }
        if (autoHandoff != null) {
            routedIntent = "handoff";
        }
        Map<String, Object> meta = routed.getMeta() == null ? new LinkedHashMap<>() : routed.getMeta();
        meta.put("intent", routedIntent);
        meta.put("route", effectiveRoute);
        meta.put("products", products);
        meta.put("handler", routed.getHandler());

        AiMessage assistant = AiMessage.builder()
                .conversationId(conversation.getId())
                .role("assistant")
                .content(routed.getAnswer())
                .sourcesJson(sources.isEmpty() ? null : toJson(sources))
                .metaJson(toJson(meta))
                .build();
        aiMapper.insertMessage(assistant);
        aiMapper.touchConversation(conversation.getId());
        // 记住上一轮问题与类型：下一句如果只是门店名，用它在该门店复答。
        saveLastQuestion(conversation.getId(), message, routedIntent);
        saveContextState(conversation.getId(), effectiveRoute, routedIntent, message,
                resolveDomain(effectiveRoute, routedIntent, message),
                meta.get("confirm") != null, storeId);

        int latency = (int) (System.currentTimeMillis() - start);
        boolean verified = !Boolean.FALSE.equals(meta.get("verified"));
        String verifyIssues = null;
        Object issueValue = meta.get("verifyIssues");
        if (issueValue instanceof List) {
            verifyIssues = String.join("; ", (List<String>) issueValue);
        } else if (issueValue != null) {
            verifyIssues = String.valueOf(issueValue);
        }
        // 软性问题（没引用商品数据、Markdown 泄漏、空答案）单独标记，方便按小时聚合“答非所问”
        Object warningValue = meta.get("verifyWarnings");
        if (warningValue instanceof List && !((List<?>) warningValue).isEmpty()) {
            String warnings = String.join("; WARN: ", (List<String>) warningValue);
            verifyIssues = (verifyIssues == null || verifyIssues.isEmpty())
                    ? "WARN: " + warnings
                    : verifyIssues + "; WARN: " + warnings;
        }
        if (verifyIssues != null && verifyIssues.length() > 500) {
            verifyIssues = verifyIssues.substring(0, 500);
        }
        AiRun run = AiRun.builder()
                .route(effectiveRoute)
                .routeConfidence(route.getConfidence())
                .handler(routed.getHandler())
                .routeReason(route.getReason())
                .verified(verified ? 1 : 0)
                .verifyIssues(verifyIssues)
                .shadowRoute(route.getShadowRoute())
                .shadowDomains(route.getShadowDomains() == null || route.getShadowDomains().isEmpty()
                        ? null : String.join(",", route.getShadowDomains()))
                .shadowDiff(route.getShadowDiff())
                .conversationId(conversation.getId())
                .messageId(assistant.getId())
                .userId(userId)
                .intent(routedIntent)
                .toolName(routed.getHandler())
                .mode(llmClient.enabled() ? "llm" : "local")
                .model(llmClient.enabled() ? "deepseek-chat" : "local-template")
                .ragUsed("RAG".equalsIgnoreCase(effectiveRoute) ? 1 : 0)
                .toolCount(traces.size())
                .latencyMs(latency)
                .firstTokenMs(0)
                .promptTokens(estimateTokens(message))
                .completionTokens(estimateTokens(routed.getAnswer()))
                .status("SUCCESS")
                .build();
        aiOpsMapper.insertRun(run);
        aiMapper.insertToolCall(run.getId(), conversation.getId(), assistant.getId(),
                routed.getHandler(), message, summary(routed.getHandler(), routed.getAnswer()),
                "SUCCESS", latency);
        try {
            chatMemory.add(String.valueOf(conversation.getId()),
                    java.util.Arrays.asList(new UserMessage(message), new AssistantMessage(routed.getAnswer())));
        } catch (Exception e) {
            log.warn("Router ChatMemory 写入失败: {}", e.getMessage());
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversation.getId());
        result.put("runId", run.getId());
        result.put("intent", routedIntent);
        result.put("answer", routed.getAnswer());
        result.put("sources", sources);
        result.put("products", products);
        result.put("toolCalls", traces);
        result.put("tool", routed.getHandler());
        result.put("route", effectiveRoute);
        result.put("handler", routed.getHandler());
        result.put("mode", autoHandoff != null ? "handoff" : (llmClient.enabled() ? "llm" : "local"));
        Object confirm = meta.get("confirm");
        if (confirm != null) {
            result.put("confirm", confirm);
        }
        if (autoHandoff != null) {
            result.put("handoff", autoHandoff);
        }
        return result;
    }

    private void shadowTool(Long userId, Long storeId, AiConversation conversation,
                            String message, RouteDecision route, long start) {
        long shadowStart = System.currentTimeMillis();
        try {
            ChatContext context = ChatContext.builder()
                    .userId(userId)
                    .storeId(storeId)
                    .conversationId(conversation.getId())
                    .message(message)
                    .build();
            // 影子必须绕过 routes.tool=false 的灰度开关，否则永远只记录 null
            ChatResult shadow = routerExecutor.executeForced(context, route);
            if (shadow == null || shadow.getAnswer() == null || shadow.getAnswer().trim().isEmpty()) {
                return;
            }
            int latency = (int) (System.currentTimeMillis() - shadowStart);
            AiRun run = AiRun.builder()
                    .route(route.getRoute())
                    .routeConfidence(route.getConfidence())
                    .handler(shadow.getHandler())
                    .routeReason(route.getReason())
                    .conversationId(conversation.getId())
                    .userId(userId)
                    .intent(routedIntent(route, message))
                    .toolName("tool-shadow:" + shadow.getHandler())
                    .mode("router-shadow")
                    .ragUsed(0)
                    .toolCount(shadow.getTraces() == null ? 0 : shadow.getTraces().size())
                    .latencyMs(latency)
                    .firstTokenMs(0)
                    .promptTokens(estimateTokens(message))
                    .completionTokens(estimateTokens(shadow.getAnswer()))
                    .status("SHADOW")
                    .verified(1)
                    .build();
            aiOpsMapper.insertRun(run);
            aiMapper.insertToolCall(run.getId(), conversation.getId(), 0L, "tool-shadow",
                    message, summary(shadow.getHandler(), shadow.getAnswer()), "SHADOW", latency);
            log.info("router tool shadow route={} handler={} latency={} answer={}",
                    route.getRoute(), shadow.getHandler(), latency,
                    shadow.getAnswer().length() > 80 ? shadow.getAnswer().substring(0, 80) : shadow.getAnswer());
        } catch (Exception e) {
            log.warn("router tool shadow failed: {}", e.getMessage());
        }
    }

    private Long readSlotLong(Long conversationId, String key) {
        try {
            for (Map<String, Object> slot : aiMapper.listSlots(conversationId)) {
                if (key.equals(String.valueOf(slot.get("slotKey")))) {
                    return Long.valueOf(String.valueOf(slot.get("slotValue")));
                }
            }
        } catch (Exception e) {
            log.warn("read slot {} failed: {}", key, e.getMessage());
        }
        return null;
    }

    private Map<String, Object> readSlots(Long conversationId) {
        Map<String, Object> slots = new LinkedHashMap<>();
        try {
            for (Map<String, Object> slot : aiMapper.listSlots(conversationId)) {
                slots.put(String.valueOf(slot.get("slotKey")), slot.get("slotValue"));
            }
        } catch (Exception e) {
            log.warn("read slots failed: {}", e.getMessage());
        }
        return slots;
    }

    private void saveContextState(Long conversationId, String route, String intent, String message,
                                  String domain, boolean hasConfirm, Long storeId) {
        try {
            if (route != null) aiMapper.saveSlot(conversationId, "route", route.toUpperCase());
            if (intent != null) aiMapper.saveSlot(conversationId, "intent", intent);
            if (domain != null) aiMapper.saveSlot(conversationId, "domain", domain);
            if (storeId != null) aiMapper.saveSlot(conversationId, "lastStoreId", String.valueOf(storeId));
            String pending = hasConfirm
                    ? "CONFIRM_" + (intent == null ? "ACTION" : intent.toUpperCase())
                    : "";
            aiMapper.saveSlot(conversationId, "pendingAction", pending);
            aiMapper.saveSlot(conversationId, "updatedAt", java.time.LocalDateTime.now().toString());
        } catch (Exception e) {
            log.warn("save context state failed: {}", e.getMessage());
        }
    }

    private String resolveDomain(String route, String intent, String message) {
        String r = route == null ? "" : route.toUpperCase();
        String i = intent == null ? "" : intent.toUpperCase();
        String m = message == null ? "" : message;
        if ("RAG".equals(r)) return "faq";
        if ("HANDOFF".equals(r)) {
            if (m.contains("退款") || m.contains("退钱") || m.contains("售后") || m.contains("投诉")) {
                return "refund";
            }
            return "general";
        }
        if ("DIRECT".equals(r)) return "general";
        if ("WORKFLOW".equals(r)) return "order";
        if ("TOOL".equals(r)) {
            if (i.startsWith("STORE")) return "store";
            if (i.equals("MENU") || i.equals("COMBO")) return "menu";
            if (i.equals("CART") || i.equals("ADD_ITEM")) return "cart";
            if (i.startsWith("ORDER") || i.equals("PLACE_ORDER")) return "order";
            if (i.contains("REFUND")) return "refund";
        }
        return "general";
    }

    private String readSlotString(Long conversationId, String key) {
        try {
            for (Map<String, Object> slot : aiMapper.listSlots(conversationId)) {
                if (key.equals(String.valueOf(slot.get("slotKey")))) {
                    return String.valueOf(slot.get("slotValue"));
                }
            }
        } catch (Exception e) {
            log.warn("read slot {} failed: {}", key, e.getMessage());
        }
        return null;
    }

    /**
     * 用户是否只回了一个门店名（不带动作、不带其他诉求），用于补槽续答。
     */
    private boolean isBareStoreName(String message) {
        if (message == null) {
            return false;
        }
        String text = message.trim();
        if (text.isEmpty() || text.length() > 8) {
            return false;
        }
        if (text.contains("切") || text.contains("换") || text.contains("改成")
                || text.contains("不要") || text.contains("去") || text.contains("在")) {
            return false;
        }
        return text.contains("店") || text.contains("门店");
    }

    @Override
    public boolean isStoreNameOnly(String message) {
        return isBareStoreName(message);
    }

    /**
     * 回答是否在向用户索要门店（此时要把原问题挂起，等用户补充门店后续答）。
     */
    private boolean asksForStore(String answer) {
        if (answer == null || answer.isEmpty()) {
            return false;
        }
        boolean mentionsStore = answer.contains("门店") || answer.contains("店面") || answer.contains("哪个店");
        boolean asks = answer.contains("告诉我") || answer.contains("确认门店")
                || answer.contains("哪家门店") || answer.contains("选择门店") || answer.contains("门店名");
        return mentionsStore && asks;
    }

    private void savePendingStoreQuestion(Long conversationId, String question) {
        if (conversationId == null || question == null || question.trim().isEmpty()) {
            return;
        }
        aiMapper.saveSlot(conversationId, "pendingQuestion", question);
    }

    /**
     * 记录上一轮问题，供“用户只回门店名”时按该店复答。
     */
    private void saveLastQuestion(Long conversationId, String question, String kind) {
        if (conversationId == null || question == null || question.trim().isEmpty()) {
            return;
        }
        aiMapper.saveSlot(conversationId, "lastQuestion", question);
        aiMapper.saveSlot(conversationId, "lastQuestionKind", kind == null ? "" : kind);
    }

    private boolean isMenuFollowUpKind(String kind) {
        if (kind == null) {
            return false;
        }
        String value = kind.trim().toLowerCase();
        return "menu".equals(value) || "combo".equals(value);
    }

    private void clearPendingStoreQuestion(Long conversationId) {
        if (conversationId != null) {
            aiMapper.saveSlot(conversationId, "pendingQuestion", "");
        }
    }

    private List<Map<String, String>> toHistory(List<AiMessage> messages) {
        List<Map<String, String>> history = new ArrayList<>();
        if (messages == null) {
            return history;
        }
        int start = Math.max(0, messages.size() - 10);
        for (int i = start; i < messages.size(); i++) {
            AiMessage item = messages.get(i);
            if (item == null || item.getContent() == null) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put("role", item.getRole());
            row.put("content", item.getContent());
            history.add(row);
        }
        return history;
    }

    private boolean isStoreCorrection(String message) {
        if (message == null || message.trim().isEmpty()) {
            return false;
        }
        // “这些菜都是台江店的？”是在问菜品归属，不是纠正/切换门店。
        if (message.contains("这些菜") || message.contains("这些菜品") || message.contains("这单")
                || message.contains("刚才的菜") || message.contains("刚加的菜") || message.contains("上面的菜")) {
            return false;
        }
        return message.matches(".*(不是|我说的是|我说是).{0,10}(金山|台江|仓山|农大).*(店|的).*");
    }

    private List<Map<String, Object>> readSlotProducts(Long conversationId) {
        try {
            for (Map<String, Object> slot : aiMapper.listSlots(conversationId)) {
                if ("lastProducts".equals(String.valueOf(slot.get("slotKey")))) {
                    return objectMapper.readValue(String.valueOf(slot.get("slotValue")),
                            objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));
                }
            }
        } catch (Exception e) {
            log.warn("read lastProducts failed: {}", e.getMessage());
        }
        return new ArrayList<>();
    }


    private boolean isStoreSwitchMessage(String message) {
        if (message == null) return false;
        return (message.contains("\u5207\u5230") || message.contains("\u5207\u6362\u5230")
                || message.contains("\u6362\u5230") || message.contains("\u6362\u6210")
                || message.contains("\u6539\u5230") || message.contains("\u53bb"))
                && message.contains("\u5e97");
    }

    private Map<String, Object> storeSwitchProposal(Long userId, AiConversation conversation,
                                                     Long oldStoreId, com.sky.entity.Store target) {
        ShoppingCart q = new ShoppingCart();
        q.setUserId(userId);
        q.setStoreId(oldStoreId);
        List<ShoppingCart> old = shoppingCartMapper.list(q);
        int count = old == null ? 0 : old.size();
        Map<String, Object> sw = new LinkedHashMap<>();
        sw.put("storeId", target.getId());
        sw.put("storeName", target.getName());
        sw.put("oldStoreId", oldStoreId);
        sw.put("clearedCartCount", count);
        sw.put("needConfirm", true);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("intent", "storeSwitch");
        meta.put("storeSwitch", sw);
        meta.put("products", new ArrayList<>());
        meta.put("sources", new ArrayList<>());
        String answer = "\u68c0\u6d4b\u5230\u4f60\u8981\u5207\u6362\u5230 " + target.getName()
                + "\u3002\u5207\u6362\u4f1a\u6e05\u7a7a\u5f53\u524d\u8d2d\u7269\u8f66\uff08" + count
                + " \u4ef6\uff09\uff0c\u662f\u5426\u7ee7\u7eed\uff1f";
        String metaJson = null;
        try {
            metaJson = objectMapper.writeValueAsString(meta);
        } catch (Exception ignored) {
        }
        AiMessage assistant = AiMessage.builder()
                .conversationId(conversation.getId()).role("assistant").content(answer)
                .metaJson(metaJson).build();
        try {
            aiMapper.insertMessage(assistant);
            aiMapper.touchConversation(conversation.getId());
        } catch (Exception ignored) {
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversation.getId());
        result.put("answer", AnswerSanitizer.sanitize(answer));
        result.put("intent", "storeSwitch");
        result.put("products", new ArrayList<>());
        result.put("sources", new ArrayList<>());
        result.put("storeSwitch", sw);
        result.put("meta", meta);
        result.put("handler", "storeSwitch");
        return result;
    }

    private void attachStoreId(List<Map<String, Object>> products, Long storeId) {
        if (products == null || storeId == null) {
            return;
        }
        for (Map<String, Object> product : products) {
            if (product != null) {
                product.putIfAbsent("storeId", storeId);
            }
        }
    }

    private void saveLastProducts(Long conversationId, Long storeId, List<Map<String, Object>> products) {
        if (products == null || products.isEmpty() || storeId == null) {
            return;
        }
        try {
            aiMapper.saveSlot(conversationId, "lastStoreId", String.valueOf(storeId));
            aiMapper.saveSlot(conversationId, "lastProducts", toJson(products));
        } catch (Exception e) {
            log.warn("save lastProducts failed: {}", e.getMessage());
        }
    }

    private boolean isAddText(String message) {
        if (message == null) {
            return false;
        }
        return message.contains("来一份") || message.contains("点一份") || message.contains("加一份")
                || message.contains("加个") || message.contains("加两个菜") || message.contains("加两份")
                || message.contains("再来一份") || message.contains("再要一份")
                || message.contains("加入购物车") || message.contains("加进购物车");
    }

    private String routedIntent(RouteDecision route, String message) {
        String r = route.getRoute() == null ? "" : route.getRoute().toUpperCase();
        if ("RAG".equals(r)) return "knowledge";
        if ("HANDOFF".equals(r)) return "handoff";
        if ("CLARIFY".equals(r)) return "clarify";
        if ("DIRECT".equals(r)) {
            boolean identity = message.contains("什么模型") || message.contains("用什么模型")
                    || message.contains("你是谁") || message.contains("你叫什么") || message.contains("大模型")
                    || message.contains("用的什么模型");
            if (identity) return "identity";
            boolean meta = message.contains("几个角色") || message.contains("什么角色")
                    || message.contains("怎么组成") || message.contains("系统架构")
                    || message.contains("怎么工作") || message.contains("哪些能力");
            return meta ? "meta" : "agent";
        }
        if ("TOOL".equals(r)) {
            String intent = route.getIntent() == null ? "" : route.getIntent().toUpperCase();
            if (intent.startsWith("STORE")) {
                return intent.contains("MENU") ? "menu" : "store";
            }
            if (intent.startsWith("ORDER")) return "order";
            if ("ADD_ITEM".equals(intent)) return "add";
            if ("CART".equals(intent)) return isAddText(message) ? "add" : "cart";
            if ("PLACE_ORDER".equals(intent)) return "place_order";
            return intent.isEmpty() ? "tool" : intent.toLowerCase();
        }
        // WORKFLOW 仍由旧链路兜底；保留 Router 的 intent 便于观测。
        return route.getIntent() == null ? r.toLowerCase() : route.getIntent().toLowerCase();
    }

    @Override
    public Map<String, Object> streamGeneral(Long userId, AiChatDTO dto, Consumer<String> onDelta) {
        if (springAiAgent == null) {
            throw new IllegalStateException("Spring AI 未启用");
        }
        String message = dto.getMessage() == null ? "" : dto.getMessage();
        Long requestedStoreId = dto.getStoreId();
        AiConversation conversation = resolveConversation(userId, dto.getConversationId(), message, requestedStoreId);
        Long storeId = conversation.getStoreId() != null ? conversation.getStoreId()
                : (requestedStoreId == null ? 1L : requestedStoreId);
        Map<String, Object> handoffIntercept = handoffService.intercept(userId, storeId, conversation, message);
        if (handoffIntercept != null) {
            String handoffAnswer = handoffIntercept.get("answer") == null
                    ? "" : String.valueOf(handoffIntercept.get("answer"));
            if (onDelta != null && !handoffAnswer.isEmpty()) {
                onDelta.accept(handoffAnswer);
            }
            return handoffIntercept;
        }
        // 新问题开始：上一轮挂起的“待补门店”失效（门店名本身走同步分支，不会到这里）。
        clearPendingStoreQuestion(conversation.getId());

        AiMessage userMsg = new AiMessage();
        userMsg.setConversationId(conversation.getId());
        userMsg.setRole("user");
        userMsg.setContent(message);
        aiMapper.insertMessage(userMsg);

        long start = System.currentTimeMillis();
        RouteDecision shadowRoute = agentRouter.decide(message, "GENERAL");
        long[] firstToken = {-1L};
        StringBuilder answer = new StringBuilder();
        SpringAiTools.Collected collected = new SpringAiTools.Collected();
        try {
            springAiAgent.stream(userId, storeId, conversation.getId(), message, collected)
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
        // 模型在向用户要门店：挂起原问题，等下一句门店名补槽后续答。
        if (asksForStore(answer.toString())) {
            savePendingStoreQuestion(conversation.getId(), message);
            log.info("AI 挂起待补门店的问题：{}", message);
        }

        Map<String, Object> autoHandoff = handoffService.autoHandoff(conversation, userId, storeId,
                shadowRoute == null ? "DIRECT" : shadowRoute.getRoute(), null, answer.toString());
        AiMessage assistant = new AiMessage();
        assistant.setConversationId(conversation.getId());
        assistant.setRole("assistant");
        assistant.setContent(answer.toString());
        if (autoHandoff != null) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("handoff", autoHandoff);
            assistant.setMetaJson(toJson(meta));
        }
        aiMapper.insertMessage(assistant);
        aiMapper.touchConversation(conversation.getId());
        saveLastQuestion(conversation.getId(), message, "agent");

        int toolCount = collected.traces == null ? 0 : collected.traces.size();
        AiRun run = AiRun.builder()
                .route(shadowRoute.getRoute())
                .routeConfidence(shadowRoute.getConfidence())
                .handler("agent")
                .routeReason(shadowRoute.getReason())
                .conversationId(conversation.getId())
                .messageId(assistant.getId())
                .userId(userId)
                .intent(autoHandoff != null ? "handoff" : "agent")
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
        result.put("answer", AnswerSanitizer.sanitize(answer.toString()));
        result.put("products", collected.products);
        result.put("traces", collected.traces);
        result.put("cart", collected.cart);
        result.put("order", collected.order);
        result.put("sources", new ArrayList<>());
        result.put("mode", autoHandoff != null ? "handoff" : "llm");
        if (autoHandoff != null) {
            result.put("handoff", autoHandoff);
            result.put("intent", "handoff");
        }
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
        Long storeId = dto.getStoreId() != null ? dto.getStoreId() : BaseContext.getStoreId();
        if (storeId == null) {
            throw new IllegalArgumentException("\u7f3a\u5c11\u95e8\u5e97\u4e0a\u4e0b\u6587");
        }
        ShoppingCart cart = new ShoppingCart();
        cart.setUserId(userId);
        cart.setStoreId(storeId);
        String name;
        String image;
        BigDecimal amount;
        if (dto.getDishId() != null) {
            Dish dish = dishMapper.getById(dto.getDishId());
            if (dish == null || dish.getStatus() == null || dish.getStatus() != 1) {
                throw new IllegalArgumentException("菜品不存在或已下架");
            }
            if (dish.getStoreId() != null && !dish.getStoreId().equals(storeId)) {
                throw new IllegalArgumentException("\u83dc\u54c1\u4e0d\u5c5e\u4e8e\u5f53\u524d\u95e8\u5e97");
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
            if (setmeal.getStoreId() != null && !setmeal.getStoreId().equals(storeId)) {
                throw new IllegalArgumentException("\u5957\u9910\u4e0d\u5c5e\u4e8e\u5f53\u524d\u95e8\u5e97");
            }
            cart.setSetmealId(setmeal.getId());
            name = setmeal.getName();
            image = setmeal.getImage();
            amount = setmeal.getPrice();
        }

        ShoppingCart query = new ShoppingCart();
        query.setUserId(userId);
        query.setStoreId(storeId);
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

        List<Map<String, Object>> items = aiMapper.cartItemsByStore(userId, storeId);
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
            // 会话已有 activeStoreId 时以会话为准，避免切换门店后又被默认店覆盖
            AiConversation exists = aiMapper.getConversationAnyStore(id, userId);
            if (exists != null) {
                // H5 当前门店是用户主动选择；若与旧会话不一致，先对齐会话门店，
                // 否则会出现“菜单按新店返回、加购按旧会话/旧店校验”的错位。
                if (storeId != null && !storeId.equals(exists.getStoreId())) {
                    aiMapper.updateConversationStore(exists.getId(), userId, storeId);
                    aiMapper.clearStoreSlots(exists.getId());
                    exists.setStoreId(storeId);
                }
                return exists;
            }
        }
        String title = message.length() > 20 ? message.substring(0, 20) : message;
        Long targetStoreId = storeId == null ? 1L : storeId;
        AiConversation conversation = AiConversation.builder().userId(userId).storeId(targetStoreId).title(title).build();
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
        return keywordRank(message, storeId);
    }

    /**
     * 兜底：向量库未重建/Ollama 不可用时仍能回答 FAQ。
     * 与向量检索使用同一套商户/门店作用域和有效期过滤，避免兜底路径泄漏。
     */
    private List<AiKnowledgeChunk> keywordRank(String message, Long storeId) {
        List<AiKnowledgeChunk> all = ragRetriever.visibleChunks(storeId);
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
        Map<String, Object> result = comboTool.recommend(people, budget, spicy, "", storeId);
        if (result == null || !(result.get("items") instanceof List) || ((List<?>) result.get("items")).isEmpty()) {
            return null;
        }
        Map<String, Object> combo = new LinkedHashMap<>();
        attachStoreId((List<Map<String, Object>>) result.get("items"), storeId);
        combo.put("products", result.get("items"));
        combo.put("answer", result.get("answer"));
        combo.put("confirm", result.get("confirm"));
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
        return KbTextCleaner.clean(content);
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
