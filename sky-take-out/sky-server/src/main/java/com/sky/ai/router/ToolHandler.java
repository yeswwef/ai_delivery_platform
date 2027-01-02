package com.sky.ai.router;

import com.sky.ai.agent.SpringAiAgent;
import com.sky.ai.agent.tool.ComboTool;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import com.sky.entity.ShoppingCart;
import com.sky.entity.Store;
import com.sky.mapper.AiMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.StoreQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class ToolHandler implements RouteHandler {

    private final SpringAiAgent springAiAgent;
    private final com.sky.ai.LlmClient llmClient;
    private final StoreQueryService storeQueryService;
    private final ToolGuard toolGuard;
    private final OrderMapper orderMapper;
    private final OrderDetailMapper orderDetailMapper;
    private final ShoppingCartMapper shoppingCartMapper;
    private final AiMapper aiMapper;
    private final ComboTool comboRecommendTool;

    private static final Pattern QUANTITY = Pattern.compile("(\\d+)\\s*(份|个|碗|杯|瓶|只|根|串)?");

    @Override
    public String route() {
        return "TOOL";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        try {
            toolGuard.check(context, decision);
        } catch (ToolGuardException e) {
            return ChatResult.builder()
                    .answer("工具调用被安全策略拦截：" + e.getMessage())
                    .sources(Collections.emptyList())
                    .handler("ToolHandler")
                    .route("TOOL")
                    .build();
        }
        String intent = decision == null || decision.getIntent() == null ? "" : decision.getIntent().toUpperCase();
        String orderFaq = orderFaqAnswer(context.getMessage());
        if (orderFaq != null) {
            return ChatResult.builder()
                    .answer(orderFaq)
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "orderFaq", "status", "SUCCESS")))
                    .handler("orderFaq")
                    .route("TOOL")
                    .build();
        }
        if ("STORE_ATTRIBUTION".equals(intent)) {
            return ChatResult.builder()
                    .answer(storeQueryService.attributionAnswer(context.getLastStoreId(), context.getStoreId()))
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "getStoreInfo", "status", "SUCCESS")))
                    .handler("getStoreInfo")
                    .route("TOOL")
                    .build();
        }
        if ("STORE_LIST".equals(intent)) {
            List<Store> stores = storeQueryService.search("");
            StringBuilder answer = new StringBuilder("当前营业门店共").append(stores.size()).append("家：");
            for (int i = 0; i < stores.size(); i++) {
                Store s = stores.get(i);
                if (i > 0) {
                    answer.append("；");
                }
                answer.append(s.getName()).append("（ID ").append(s.getId()).append("）")
                        .append("，地址 ").append(s.getAddress() == null ? "-" : s.getAddress())
                        .append("，营业时间 ").append(s.getOpenTime()).append("-").append(s.getCloseTime())
                        .append("，配送费 ¥").append(s.getDeliveryFee() == null ? "0" : s.getDeliveryFee())
                        .append("，起送 ¥").append(s.getMinDeliveryAmount() == null ? "0" : s.getMinDeliveryAmount());
            }
            return ChatResult.builder()
                    .answer(answer.toString())
                    .products(Collections.emptyList())
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "listStores", "status", "SUCCESS")))
                    .handler("listStores")
                    .route("TOOL")
                    .build();
        }
        if ("STORE_SWITCH".equals(intent)) {
            Store target = storeQueryService.resolve(context.getMessage());
            String answer = target == null
                    ? "请告诉我要切换到哪家门店，例如金山店、台江店或仓山万达店。"
                    : "检测到你要切换到「" + target.getName() + "」，请在门店选择器中确认切换。";
            return ChatResult.builder()
                    .answer(answer)
                    .products(Collections.emptyList())
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "getStoreInfo", "status", "SUCCESS")))
                    .handler("storeSwitch")
                    .route("TOOL")
                    .build();
        }        if ("STORE_INFO".equals(intent)) {
            return ChatResult.builder()
                    .answer(storeQueryService.storeInfoAnswer(context.getStoreId()))
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "getStoreInfo", "status", "SUCCESS")))
                    .handler("getStoreInfo")
                    .route("TOOL")
                    .build();
        }
        if ("MENU".equals(intent)) {
            List<Map<String, Object>> items = storeQueryService.menu(context.getStoreId(), null, null);
            String message = context.getMessage() == null ? "" : context.getMessage();
            // 去掉“台江店/本店”这类门店前缀，属性判断和菜名筛选只看真正的问题。
            String question = storeQueryService.stripStoreReference(message);
            String capability = menuCapabilityAnswer(question, items);
            if (capability != null) {
                return ChatResult.builder()
                        .answer(capability)
                        .products(mentionedProducts(capability, items))
                        .sources(Collections.emptyList())
                        .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                        .handler("searchMenu")
                        .route("TOOL")
                        .build();
            }
            if (isAttributeQuestion(question) && !items.isEmpty()) {
                String generated = attributeAnswer(question, items);
                if (generated != null) {
                    // 只把答案里真正提到的菜挂成商品卡：答"没有/无法确认"时别再把整份菜单甩给前端
                    List<Map<String, Object>> shown = mentionedProducts(generated, items);
                    return ChatResult.builder()
                            .answer(generated)
                            .products(shown)
                            .sources(Collections.emptyList())
                            .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                            .handler("searchMenu")
                            .route("TOOL")
                            .build();
                }
            }
            // 按名词筛选：用户问“有什么鱼/有没有鸡”时只列相关菜品，而不是整份菜单。
            String nameQuery = nameQuery(question);
            if (nameQuery.isEmpty()) {
                String generic = genericMenuAnswer(items);
                return ChatResult.builder()
                        .answer(generic)
                        .products(mentionedProducts(generic, items))
                        .sources(Collections.emptyList())
                        .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                        .handler("searchMenu")
                        .route("TOOL")
                        .build();
            }
            List<Map<String, Object>> listed = filterItems(items, nameQuery);
            StringBuilder answer = new StringBuilder("\u5f53\u524d\u5728\u552e\uff1a");
            if (listed.isEmpty()) {
                answer.setLength(0);
                answer.append("\u5f53\u524d\u95e8\u5e97\u6ca1\u6709\u627e\u5230\u4e0e\u300c").append(nameQuery)
                        .append("\u300d\u5339\u914d\u7684\u83dc\u54c1\uff0c\u5728\u552e\u6709\uff1a");
                listed = items;
            }
            for (int i = 0; i < listed.size(); i++) {
                Map<String, Object> item = listed.get(i);
                answer.append(i == 0 ? "" : "\uff1b").append(item.get("name")).append(" \u00a5").append(item.get("price"));
            }
            return ChatResult.builder()
                    .answer(answer.toString())
                    .products(listed)
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                    .handler("searchMenu")
                    .route("TOOL")
                    .build();
        }
        if ("COMBO".equals(intent)) {
            return handleCombo(context);
        }
        if ("CART".equals(intent) || "ADD_ITEM".equals(intent)) {
            return handleCart(context, intent);
        }
        Map<String, Object> storeAnswer = storeQueryService.tryAnswer(context.getMessage());
        if (storeAnswer != null && storeAnswer.get("answer") != null
                && !String.valueOf(storeAnswer.get("answer")).isEmpty()) {
            List<Map<String, Object>> products = storeAnswer.get("products") instanceof List
                    ? (List<Map<String, Object>>) storeAnswer.get("products") : Collections.emptyList();
            return ChatResult.builder()
                    .answer(String.valueOf(storeAnswer.get("answer")))
                    .products(products)
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                    .handler("searchMenu")
                    .route("TOOL")
                    .build();
        }
        if (intent.startsWith("ORDER")) {
            Orders order = orderMapper.latestByUserAndStore(context.getUserId(), context.getStoreId());
            if (order == null) {
                return ChatResult.builder()
                        .answer("当前门店暂未查询到您的订单。")
                        .sources(Collections.emptyList())
                        .traces(List.of(Map.of("name", "getLatestOrder", "status", "EMPTY")))
                        .handler("getLatestOrder")
                        .route("TOOL")
                        .build();
            }
            StringBuilder answer = new StringBuilder("最近一笔订单" + order.getNumber() + "，状态：" + orderStatusText(order.getStatus()) + "，金额：¥" + order.getAmount());
            List<OrderDetail> details = orderDetailMapper.detailByOrderId(order.getId());
            if (details != null && !details.isEmpty()) {
                answer.append("。菜品：");
                for (int i = 0; i < details.size(); i++) {
                    OrderDetail d = details.get(i);
                    answer.append(i == 0 ? "" : "、").append(d.getName()).append("×").append(d.getNumber());
                }
            }
            return ChatResult.builder()
                    .answer(answer.toString())
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "getLatestOrder", "status", "SUCCESS")))
                    .handler("getLatestOrder")
                    .route("TOOL")
                    .build();
        }
        SpringAiAgent.Result result;
        try {
            result = toolGuard.call(context, () -> springAiAgent.run(
                    context.getUserId() == null ? 5L : context.getUserId(),
                    context.getStoreId(),
                    context.getConversationId() == null ? 0L : context.getConversationId(),
                    context.getMessage()));
        } catch (ToolGuardException e) {
            return ChatResult.builder()
                    .answer("工具调用暂时不可用：" + e.getMessage())
                    .sources(Collections.emptyList())
                    .handler("ToolHandler")
                    .route("TOOL")
                    .build();
        }
        if (result == null) {
            return ChatResult.builder()
                    .answer("\u5de5\u5177\u6682\u65f6\u6ca1\u6709\u8fd4\u56de\u7ed3\u679c\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5\u3002")
                    .sources(Collections.emptyList())
                    .handler("ToolHandler")
                    .route("TOOL")
                    .build();
        }
        String handlerName = intent.startsWith("ORDER") ? "getLatestOrder"
                : "CART".equals(intent) || "ADD_ITEM".equals(intent) ? "getCart"
                : "COMBO".equals(intent) ? "recommendCombo"
                : "PLACE_ORDER".equals(intent) ? "placeOrder" : "ToolHandler";
        String toolAnswer = result.getAnswer();
        if ("COMBO".equals(intent) && toolAnswer != null && !toolAnswer.contains("合计")) {
            toolAnswer = toolAnswer + " 合计以结算页为准。";
        }
        return ChatResult.builder()
                .answer(toolAnswer)
                .products(result.getProducts())
                .sources(Collections.emptyList())
                .traces(result.getTraces())
                .meta(null)
                .handler(handlerName)
                .route("TOOL")
                .build();
    }
    private ChatResult handleCombo(ChatContext context) {
        String message = context.getMessage() == null ? "" : context.getMessage();
        List<Map<String, Object>> items;
        String answer;
        List<Map<String, Object>> traces;
        SpringAiAgent.Result result = null;

        // 明确给了人数+预算时走规则配餐：价格、合计、份数全部来自菜单，不交给模型改写。
        if (!isConfirmMessage(message)) {
            Integer people = parsePeople(message);
            BigDecimal budget = parseBudget(message);
            if (people != null && budget == null
                    && containsAnyText(message, "\u6e05\u6de1", "\u4e0d\u8fa3")) {
                Map<String, Object> combo = comboRecommendTool.recommendLight(people, context.getStoreId());
                return deterministicCombo(context, combo, false);
            }
            if (people != null && budget != null) {
                Boolean spicy = containsAnyText(message, "\u4e0d\u5403\u8fa3", "\u4e0d\u8fa3", "\u4e0d\u5403\u8fa3\u6912", "\u6e05\u6de1")
                        ? Boolean.FALSE : (message.contains("\u8fa3") ? Boolean.TRUE : null);
                boolean mild = containsAnyText(message, "\u5c0f\u5b69", "\u513f\u7ae5", "\u5e7c\u513f",
                        "\u8001\u4eba", "\u5b55\u5987", "\u5e26\u5b69\u5b50");
                Map<String, Object> combo = comboRecommendTool.recommend(people, budget, spicy, "",
                        context.getStoreId(), mild);
                return deterministicCombo(context, combo, mild);
            }
        }
        // 多轮“好/要/都要/就这样”：沿用上一轮推荐，不再让模型重新生成一桌。
        // 即使用户没有经过 combo 推荐，只要上一轮明确列出了菜名，也从当前门店菜单恢复商品，避免确认时丢卡。
        if (isConfirmMessage(message)) {
            List<Map<String, Object>> candidates = context.getLastProducts();
            if (candidates == null || candidates.isEmpty()) {
                candidates = new ArrayList<>(storeQueryService.menu(context.getStoreId(), null, null));
            }
            items = selectMentioned(candidates, context);
            answer = "确认把以下 " + items.size() + " 件加入购物车吗？";
            traces = List.of(Map.of("name", "recommendCombo", "status", "SUCCESS"));
        } else if (isComboFollowUp(message)) {
            // “还有吗/换一批/再来一份”是上一轮配餐的省略追问，必须用已保存的槽位/lastProducts
            // 确定性处理，不能把 null 从 handler 漏回去触发 legacy 重新路由。
            Map<String, Object> slots = context.getSlots() == null
                    ? Collections.emptyMap() : context.getSlots();
            Integer people = slotInt(slots.get("people"));
            BigDecimal budget = slotDecimal(slots.get("budget"));
            Boolean spicy = slotSpicy(slots.get("spicy"));
            if (people != null && budget != null) {
                Map<String, Object> combo = comboRecommendTool.recommend(
                        people, budget, spicy, "", context.getStoreId(), false);
                return deterministicCombo(context, combo, false);
            }
            items = context.getLastProducts() == null
                    ? Collections.emptyList() : context.getLastProducts();
            answer = items.isEmpty()
                    ? "当前门店暂无更多可推荐菜品，请补充人数和预算。"
                    : "按上一轮条件，当前门店可推荐这些菜品，确认后可加入购物车。";
            traces = List.of(Map.of("name", "recommendCombo", "status", "SUCCESS"));
        } else {
            try {
                result = toolGuard.call(context, () -> springAiAgent.run(
                        context.getUserId() == null ? 5L : context.getUserId(),
                        context.getStoreId(),
                        context.getConversationId() == null ? 0L : context.getConversationId(),
                        message));
            } catch (ToolGuardException e) {
                return ChatResult.builder()
                        .answer("配餐暂时不可用：" + e.getMessage())
                        .sources(Collections.emptyList())
                        .handler("recommendCombo")
                        .route("TOOL")
                        .build();
            }
            if (result == null) {
                return null;
            }
            items = result.getProducts() == null ? Collections.emptyList() : result.getProducts();
            answer = result.getAnswer();
            traces = result.getTraces();
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("intent", "combo");
        Map<String, Object> comboConfirm = new LinkedHashMap<>();
        comboConfirm.put("type", "combo");
        comboConfirm.put("storeId", context.getStoreId());
        comboConfirm.put("items", items);
        meta.put("confirm", comboConfirm);
        if (items.isEmpty()) {
            return ChatResult.builder()
                    .answer(answer == null || answer.isEmpty() ? "当前门店暂无可推荐菜品。" : answer)
                    .sources(Collections.emptyList())
                    .traces(traces)
                    .meta(meta)
                    .handler("recommendCombo")
                    .route("TOOL")
                    .build();
        }
        if (answer == null || answer.isEmpty()) {
            answer = "给你配了 " + items.size() + " 件，确认后加入购物车。";
        }
        if (!answer.contains("合计")) {
            answer = answer + " 合计以结算页为准。";
        }
        return ChatResult.builder()
                .answer(answer)
                .products(items)
                .sources(Collections.emptyList())
                .traces(traces)
                .meta(meta)
                .handler("recommendCombo")
                .route("TOOL")
                .build();
    }

    /**
     * 规则配餐结果直接出答案：菜品、单价、合计都来自菜单表，避免模型把“合计”改写成“人均”。
     */
    private ChatResult deterministicCombo(ChatContext context, Map<String, Object> combo, boolean mild) {
        List<Map<String, Object>> items = combo.get("items") instanceof List
                ? (List<Map<String, Object>>) combo.get("items") : Collections.emptyList();
        Object answerObj = combo.get("answer");
        String answer = answerObj == null ? "" : String.valueOf(answerObj);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("intent", "combo");
        Map<String, Object> confirm = new LinkedHashMap<>();
        confirm.put("type", "combo");
        confirm.put("storeId", context.getStoreId());
        confirm.put("items", items);
        confirm.put("total", combo.get("total"));
        meta.put("confirm", confirm);
        if (mild) {
            answer = answer + "\u83dc\u5355\u672a\u6807\u6ce8\u9002\u7528\u4eba\u7fa4\uff0c\u4e0b\u5355\u524d\u5efa\u8bae\u548c\u95e8\u5e97\u786e\u8ba4\u3002";
        }
        return ChatResult.builder()
                .answer(answer)
                .products(items)
                .sources(Collections.emptyList())
                .traces(List.of(Map.of("name", "recommendCombo", "status", "SUCCESS")))
                .meta(meta)
                .handler("recommendCombo")
                .route("TOOL")
                .build();
    }

    /**
     * 订单规则问答：这些问题不查库，直接给可执行的处理办法。
     */
    private String orderFaqAnswer(String message) {
        if (message == null || message.isEmpty()) {
            return null;
        }
        if (containsAnyText(message, "\u6539\u5730\u5740", "\u4fee\u6539\u5730\u5740", "\u6362\u5730\u5740",
                "\u5730\u5740\u586b\u9519", "\u6539\u6536\u8d27\u5730\u5740")) {
            return "\u8ba2\u5355\u63d0\u4ea4\u540e\u6536\u8d27\u5730\u5740\u4e0d\u80fd\u76f4\u63a5\u4fee\u6539\u3002"
                    + "\u8fd8\u6ca1\u652f\u4ed8\u7684\uff0c\u53ef\u4ee5\u5728\u8ba2\u5355\u8be6\u60c5\u9875\u53d6\u6d88\u540e\u91cd\u65b0\u4e0b\u5355\uff1b"
                    + "\u5df2\u652f\u4ed8\u6216\u6b63\u5728\u914d\u9001\u7684\uff0c\u5efa\u8bae\u76f4\u63a5\u8054\u7cfb\u95e8\u5e97\u8bf4\u660e\u60c5\u51b5\uff0c"
                    + "\u95e8\u5e97\u7535\u8bdd\u5728\u95e8\u5e97\u9875\u3002";
        }
        if (containsAnyText(message, "\u8ba2\u5355\u53f7", "\u5355\u53f7")
                && containsAnyText(message, "\u5728\u54ea", "\u54ea\u91cc", "\u600e\u4e48\u770b",
                "\u600e\u4e48\u67e5", "\u5982\u4f55\u67e5", "\u600e\u4e48\u83b7\u53d6")) {
            return "\u8ba2\u5355\u53f7\u5728\u300c\u6211\u7684-\u5168\u90e8\u8ba2\u5355\u300d\u91cc\u70b9\u8fdb\u8ba2\u5355\u8be6\u60c5\u5c31\u80fd\u770b\u5230\uff0c"
                    + "\u9996\u9875\u7684\u8ba2\u5355\u5361\u7247\u4e0a\u4e5f\u4f1a\u663e\u793a\u3002\u628a\u8ba2\u5355\u53f7\u63d0\u4f9b\u7ed9\u5ba2\u670d\uff0c\u80fd\u66f4\u5feb\u5b9a\u4f4d\u4f60\u7684\u8ba2\u5355\u3002";
        }
        if (containsAnyText(message, "\u4ec0\u4e48\u65f6\u5019\u9001", "\u591a\u4e45\u9001", "\u51e0\u70b9\u9001",
                "\u9001\u8fbe\u65f6\u95f4", "\u914d\u9001\u8fdb\u5ea6", "\u9a91\u624b\u5728\u54ea", "\u8fd8\u8981\u591a\u4e45")) {
            return "\u7cfb\u7edf\u67e5\u4e0d\u5230\u5b9e\u65f6\u9a91\u624b\u4f4d\u7f6e\uff0c\u6240\u4ee5\u7ed9\u4e0d\u4e86\u51c6\u786e\u7684\u9001\u8fbe\u65f6\u95f4\u3002"
                    + "\u4f60\u53ef\u4ee5\u5728\u8ba2\u5355\u8be6\u60c5\u9875\u770b\u914d\u9001\u8fdb\u5ea6\uff1b\u5982\u679c\u5df2\u7ecf\u8d85\u65f6\uff0c"
                    + "\u5efa\u8bae\u76f4\u63a5\u62e8\u6253\u95e8\u5e97\u7535\u8bdd\uff0c\u6216\u70b9\u300c\u8054\u7cfb\u5ba2\u670d\u300d\u8f6c\u4eba\u5de5\u6838\u5b9e\u3002";
        }
        return null;
    }

    private boolean containsAnyText(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private boolean isComboFollowUp(String message) {
        return containsAnyText(message, "\u8fd8\u6709", "\u6362\u4e00\u6279", "\u518d\u6765",
                "\u522b\u7684", "\u5176\u4ed6", "\u6362\u4e00\u4e2a");
    }

    private Integer slotInt(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).replaceAll("[^0-9]", "");
        return s.isEmpty() ? null : Integer.parseInt(s);
    }

    private BigDecimal slotDecimal(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value).replaceAll("[^0-9.]", "");
        return s.isEmpty() ? null : new BigDecimal(s);
    }

    private Boolean slotSpicy(Object value) {
        if (value == null) return null;
        String s = String.valueOf(value);
        if (s.contains("\u4e0d\u8fa3")) return Boolean.FALSE;
        if (s.contains("\u5403\u8fa3") || s.contains("\u8fa3")) return Boolean.TRUE;
        return null;
    }

    private Integer parsePeople(String message) {
        String[][] cn = {{"\u4e00", "1"}, {"\u4e24", "2"}, {"\u4e8c", "2"}, {"\u4e09", "3"}, {"\u56db", "4"},
                {"\u4e94", "5"}, {"\u516d", "6"}, {"\u4e03", "7"}, {"\u516b", "8"}, {"\u4e5d", "9"}, {"\u5341", "10"}};
        for (String[] entry : cn) {
            if (message.contains(entry[0] + "\u4eba") || message.contains(entry[0] + "\u4e2a\u4eba")) {
                return Integer.parseInt(entry[1]);
            }
        }
        for (int i = 0; i < message.length(); i++) {
            if (!Character.isDigit(message.charAt(i))) {
                continue;
            }
            int j = i;
            while (j < message.length() && Character.isDigit(message.charAt(j))) {
                j++;
            }
            String rest = message.substring(j, Math.min(j + 2, message.length()));
            if (rest.startsWith("\u4eba") || rest.startsWith("\u4e2a\u4eba")) {
                return Integer.parseInt(message.substring(i, j));
            }
            i = j;
        }
        return null;
    }

    private BigDecimal parseBudget(String message) {
        for (int i = 0; i < message.length(); i++) {
            if (!Character.isDigit(message.charAt(i))) {
                continue;
            }
            int j = i;
            while (j < message.length() && Character.isDigit(message.charAt(j))) {
                j++;
            }
            String rest = message.substring(j, Math.min(j + 2, message.length()));
            if (rest.startsWith("\u5143") || rest.startsWith("\u5757")) {
                return new BigDecimal(message.substring(i, j));
            }
            i = j;
        }
        int idx = message.indexOf("\u9884\u7b97");
        if (idx >= 0) {
            int k = idx + 2;
            while (k < message.length() && !Character.isDigit(message.charAt(k))) {
                k++;
            }
            int e = k;
            while (e < message.length() && Character.isDigit(message.charAt(e))) {
                e++;
            }
            if (e > k) {
                return new BigDecimal(message.substring(k, e));
            }
        }
        return null;
    }

    private List<Map<String, Object>> selectMentioned(List<Map<String, Object>> products, ChatContext context) {
        String lastAssistant = null;
        if (context.getHistory() != null) {
            for (int i = context.getHistory().size() - 1; i >= 0; i--) {
                Map<String, String> m = context.getHistory().get(i);
                if ("assistant".equals(m.get("role")) && m.get("content") != null) {
                    lastAssistant = m.get("content");
                    break;
                }
            }
        }
        if (lastAssistant == null || lastAssistant.isEmpty()) {
            return products;
        }
        List<Map<String, Object>> selected = new ArrayList<>();
        for (Map<String, Object> p : products) {
            String name = Objects.toString(p.get("name"), "");
            String shortName = name.contains("（") ? name.substring(0, name.indexOf('（')) : name;
            if (!shortName.isEmpty() && lastAssistant.contains(shortName)) {
                selected.add(p);
            }
        }
        if (!selected.isEmpty()) {
            return selected;
        }
        // 菜单有 25 道时不能把整张菜单当成“都要”；只有上一轮商品集合较小才整体沿用。
        return products.size() <= 6 ? products : Collections.emptyList();
    }

    private boolean isConfirmMessage(String message) {
        return message != null && (message.contains("好") || message.contains("要")
                || message.contains("可以") || message.contains("行")
                || message.contains("就这样") || message.contains("确认")
                || message.contains("加吧") || message.contains("都加"));
    }

    private ChatResult handleCart(ChatContext context, String intent) {
        String message = context.getMessage() == null ? "" : context.getMessage();
        if (message.contains("清空")) {
            shoppingCartMapper.deleteByUserAndStore(context.getUserId(), context.getStoreId());
            return ChatResult.builder()
                    .answer("已清空当前门店购物车。")
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "clearCart", "status", "SUCCESS")))
                    .handler("clearCart")
                    .route("TOOL")
                    .build();
        }
        List<Map<String, Object>> menu = storeQueryService.menu(context.getStoreId(), null, null);
        if (isAddMessage(message) || "ADD_ITEM".equals(intent)) {
            List<Map<String, Object>> candidates = new ArrayList<>(menu);
            List<Map<String, Object>> allDishes = aiMapper.topDishes(60, context.getStoreId());
            if (allDishes != null) {
                candidates.addAll(allDishes);
            }
            Map<String, Object> matched = findMenuItem(candidates, message);
            if (matched != null) {
                int quantity = parseQuantity(message);
                Map<String, Object> confirm = new LinkedHashMap<>(matched);
                confirm.put("quantity", quantity);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("confirm", confirm);
                meta.put("intent", "add");
                return ChatResult.builder()
                        .answer("找到「" + matched.get("name") + "」（¥" + matched.get("price")
                                + "）。确认加入购物车吗？")
                        .products(Collections.emptyList())
                        .sources(Collections.emptyList())
                        .traces(List.of(Map.of("name", "addToCartPreview", "status", "SUCCESS")))
                        .meta(meta)
                        .handler("addToCartPreview")
                        .route("TOOL")
                        .build();
            }
            return ChatResult.builder()
                    .answer("你想加哪一道？可以从下面选一个，或者直接说菜名。")
                    .products(menu)
                    .sources(Collections.emptyList())
                    .traces(List.of(Map.of("name", "searchMenu", "status", "SUCCESS")))
                    .handler("searchMenu")
                    .route("TOOL")
                    .build();
        }
        ShoppingCart query = new ShoppingCart();
        query.setUserId(context.getUserId());
        query.setStoreId(context.getStoreId());
        List<ShoppingCart> items = shoppingCartMapper.list(query);
        List<Map<String, Object>> products = new ArrayList<>();
        if (items != null) {
            for (ShoppingCart item : items) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", item.getId());
                row.put("name", item.getName());
                row.put("price", item.getAmount());
                row.put("number", item.getNumber());
                row.put("image", item.getImage());
                row.put("amount", item.getAmount());
                products.add(row);
            }
        }
        return ChatResult.builder()
                .answer(cartAnswer(products))
                .products(products)
                .sources(Collections.emptyList())
                .traces(List.of(Map.of("name", "getCart", "status", "SUCCESS")))
                .handler("getCart")
                .route("TOOL")
                .build();
    }

    private boolean isAddMessage(String message) {
        return message.contains("来一份") || message.contains("点一份") || message.contains("加一份")
                || message.contains("加个") || message.contains("加两个菜") || message.contains("加两份")
                || message.contains("再来一份") || message.contains("再要一份")
                || message.contains("加入购物车") || message.contains("加进购物车");
    }

    private Map<String, Object> findMenuItem(List<Map<String, Object>> menu, String message) {
        if (menu == null || message == null) {
            return null;
        }
        Map<String, Object> best = null;
        int bestLength = 0;
        for (Map<String, Object> item : menu) {
            String name = Objects.toString(item.get("name"), "");
            String shortName = name.contains("（") ? name.substring(0, name.indexOf('（')) : name;
            if (shortName.length() > bestLength && message.contains(shortName)) {
                best = item;
                bestLength = shortName.length();
            }
        }
        return best;
    }

    private int parseQuantity(String message) {
        Matcher matcher = QUANTITY.matcher(message == null ? "" : message);
        if (matcher.find()) {
            try {
                return Math.max(1, Math.min(9, Integer.parseInt(matcher.group(1))));
            } catch (NumberFormatException ignored) {
            }
        }
        return 1;
    }

    private String cartAnswer(List<Map<String, Object>> items) {
        if (items.isEmpty()) {
            return "购物车还是空的，先去首页或菜单挑点吃的吧。";
        }
        BigDecimal total = BigDecimal.ZERO;
        StringBuilder answer = new StringBuilder("购物车里现在有：");
        for (Map<String, Object> item : items) {
            int number = item.get("number") == null ? 1 : ((Number) item.get("number")).intValue();
            BigDecimal amount = item.get("amount") == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(item.get("amount")));
            total = total.add(amount.multiply(BigDecimal.valueOf(number)));
            answer.append(item.get("name")).append(" ×").append(number).append("；");
        }
        return answer.append("合计 ¥").append(total.setScale(2, BigDecimal.ROUND_HALF_UP)).append("。").toString();
    }

    private String orderStatusText(Integer status) {
        if (status == null) return "未知";
        switch (status) {
            case 1: return "待付款";
            case 2: return "待接单";
            case 3: return "已接单";
            case 4: return "派送中";
            case 5: return "已完成";
            case 6: return "已取消";
            default: return "状态" + status;
        }
    }

    private static final String MENU_PROMPT =
            "你是真香外卖的点餐顾问。只能依据给出的在售菜品回答，不得编造菜名、价格、优惠或库存。"
            + "菜品数据带辣度、烹饪方式、是否油炸和主要食材字段，属性问题必须以这些字段为准，不要从菜名猜。"
            + "推荐类问题按人数、预算、口味给组合建议，价格必须来自给的数据。"
            + "不要罗列整份菜单，也不要复述门店名；只回答用户问的那一点。"
            + "回答不超过 4 句，不要输出 Markdown 标题或列表符号。";

    private static final String[] ATTRIBUTE_WORDS = {
            "不辣", "微辣", "特辣", "辣", "清淡", "油炸", "炸", "煎", "烤", "蒸", "煮", "炖", "汤",
            "甜", "酸甜", "酸口", "酸的", "酸辣", "酸吗", "甜吗", "苦", "苦味", "苦吗", "咸鲜", "咸吗", "口味",
            "推荐", "招牌", "适合", "便宜", "性价比", "分量", "素", "荤", "小孩", "老人", "孕妇", "忌口", "过敏", "上火"};

    private static boolean isAttributeQuestion(String message) {
        if (message == null || message.isEmpty()) {
            return false;
        }
        for (String word : ATTRIBUTE_WORDS) {
            if (message.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static final String[] QUERY_NOISE = {
            "有什么", "有哪些", "有没有", "推荐", "帮我", "请问", "我想", "想吃", "来点", "来一份", "来份",
            "看一下", "看看", "一下", "什么", "哪些", "怎么", "可以", "给我", "这个", "那个", "菜单", "菜谱",
            "知道", "想知道", "问下", "麻烦问下", "麻烦",
            "辣不辣", "辣吗", "辣么", "够辣吗", "会不会辣", "甜不甜", "酸不酸", "苦不苦", "清淡不清淡", "这道菜",
            "菜品", "好吃", "好喝", "喝的", "吃的", "吗", "呢", "啊", "吧", "的", "了", "有",
            "？", "?", "，", ",", "。", "、", "！", "!", " "};

    /** 单字只在明确的品类字上做过滤，避免“有什么”残留单字误伤整份菜单。 */
    private static final String CATEGORY_CHARS = "鱼鸡虾肉蟹蛙汤饭面饼饺粥锅豆";

    /**
     * 提取用于按菜名筛选的关键词；剥离后不足 2 字且不是单字品类时返回空串（表示不过滤）。
     */
    private static String nameQuery(String question) {
        if (question == null || question.trim().isEmpty()) {
            return "";
        }
        String query = question;
        for (String noise : QUERY_NOISE) {
            query = query.replace(noise, "");
        }
        query = query.trim();
        boolean singleCategory = query.length() == 1 && CATEGORY_CHARS.contains(query);
        return query.length() < 2 && !singleCategory ? "" : query;
    }

    /**
     * 用户问“有什么鱼/有没有鸡腿”时按菜名筛选；筛不出结果返回空列表，由调用方决定怎么说。
     */
    private static List<Map<String, Object>> filterItems(List<Map<String, Object>> items, String query) {
        List<Map<String, Object>> hit = new ArrayList<>();
        if (items == null || query == null || query.isEmpty()) {
            return hit;
        }
        for (Map<String, Object> item : items) {
            String name = String.valueOf(item.get("name"));
            if (name.contains(query) || query.contains(name)) {
                hit.add(item);
            }
        }
        return hit;
    }

    /**
     * 属性类问题：菜品表已带辣度/烹饪方式/是否油炸/食材字段，先按字段确定性过滤；
     * 只有“推荐/招牌/性价比/忌口”这类没有对应字段的问题才交给模型组织语言。
     */

    /**
     * 菜单能力问答：价格排序、按品类过滤（汤/主食/饮料）。命中返回答案，否则返回 null 交给属性/菜名分支。
     */
    private String menuCapabilityAnswer(String question, List<Map<String, Object>> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        String rank = priceRankAnswer(question, items);
        if (rank != null) {
            return rank;
        }
        return categoryAnswer(question, items);
    }

    private static BigDecimal priceOf(Map<String, Object> item) {
        try {
            return new BigDecimal(String.valueOf(item.get("price")));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private static String priceRankAnswer(String question, List<Map<String, Object>> items) {
        boolean mostExpensive = containsAnyStatic(question, "最贵", "价格最高", "价格最贵");
        boolean cheapest = containsAnyStatic(question, "最便宜", "价格最低");
        if (!mostExpensive && !cheapest) {
            return null;
        }
        int count = 3;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)\\s*(道|个|款)?").matcher(question);
        if (matcher.find()) {
            try {
                count = Math.max(1, Math.min(10, Integer.parseInt(matcher.group(1))));
            } catch (NumberFormatException ignored) {
            }
        }
        List<Map<String, Object>> sorted = new ArrayList<>(items);
        sorted.sort((a, b) -> {
            int cmp = priceOf(a).compareTo(priceOf(b));
            return mostExpensive ? -cmp : cmp;
        });
        StringBuilder answer = new StringBuilder();
        answer.append("菜单里").append(mostExpensive ? "最贵的" : "最便宜的").append(Math.min(count, sorted.size())).append("道菜：");
        for (int i = 0; i < Math.min(count, sorted.size()); i++) {
            Map<String, Object> item = sorted.get(i);
            answer.append(i == 0 ? "" : "；").append(item.get("name")).append(" ¥").append(priceOf(item).setScale(2, java.math.RoundingMode.HALF_UP));
        }
        answer.append("。");
        return answer.toString();
    }

    private static String categoryAnswer(String question, List<Map<String, Object>> items) {
        boolean askSoup = containsAnyStatic(question, "汤", "羹");
        boolean askStaple = containsAnyStatic(question, "主食", "米饭", "馒头", "面条", "粉", "粥", "饺子", "花卷");
        boolean askDrink = containsAnyStatic(question, "饮料", "喝的", "酒水") && !askStaple;
        if (!askSoup && !askStaple && !askDrink) {
            return null;
        }
        if (askSoup) {
            List<Map<String, Object>> soups = new ArrayList<>();
            for (Map<String, Object> item : items) {
                String soupName = String.valueOf(item.get("name"));
                // “金汤/高汤”是口味词，不是汤类菜品，别把金汤酸菜牛蛙当成汤
                if (soupName.contains("汤") && !soupName.contains("金汤")) {
                    soups.add(item);
                }
            }
            if (soups.isEmpty()) {
                StringBuilder answer = new StringBuilder("本店在售菜品里目前没有汤类，所以辣的、不辣的汤都没有。");
                List<Map<String, Object>> light = new ArrayList<>();
                for (Map<String, Object> item : items) {
                    if (hasTaste(item, "清淡")) {
                        light.add(item);
                    }
                }
                if (!light.isEmpty()) {
                    answer.append("想吃清淡的可以点：");
                    for (int i = 0; i < Math.min(3, light.size()); i++) {
                        answer.append(i == 0 ? "" : "、").append(light.get(i).get("name"))
                                .append(" ¥").append(priceOf(light.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
                    }
                    answer.append("。");
                }
                return answer.toString();
            }
            StringBuilder answer = new StringBuilder("本店汤类：");
            for (int i = 0; i < soups.size(); i++) {
                answer.append(i == 0 ? "" : "；").append(soups.get(i).get("name"))
                        .append(" ¥").append(priceOf(soups.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
            }
            answer.append("。");
            return answer.toString();
        }
        List<Map<String, Object>> staples = new ArrayList<>();
        List<Map<String, Object>> drinks = new ArrayList<>();
        for (Map<String, Object> item : items) {
            String name = String.valueOf(item.get("name"));
            if (askStaple && isStapleName(name)) {
                staples.add(item);
            }
            if (isDrinkName(name)) {
                drinks.add(item);
            }
        }
        if (askStaple && !staples.isEmpty()) {
            StringBuilder answer = new StringBuilder("本店主食有：");
            for (int i = 0; i < staples.size(); i++) {
                answer.append(i == 0 ? "" : "、").append(staples.get(i).get("name"))
                        .append(" ¥").append(priceOf(staples.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
            }
            if (containsAnyStatic(question, "甜")) {
                List<Map<String, Object>> sweetStaples = new ArrayList<>();
                for (Map<String, Object> item : staples) {
                    if (hasTaste(item, "甜")) {
                        sweetStaples.add(item);
                    }
                }
                if (sweetStaples.isEmpty()) {
                    answer.append("，都没有标注甜口");
                    List<Map<String, Object>> sweetOthers = new ArrayList<>();
                    for (Map<String, Object> item : items) {
                        if (hasTaste(item, "甜")) {
                            sweetOthers.add(item);
                        }
                    }
                    if (!sweetOthers.isEmpty()) {
                        answer.append("；标注甜口的目前是：");
                        for (int i = 0; i < sweetOthers.size(); i++) {
                            answer.append(i == 0 ? "" : "、").append(sweetOthers.get(i).get("name"))
                                    .append(" ¥").append(priceOf(sweetOthers.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
                        }
                    }
                } else {
                    answer = new StringBuilder("甜口主食有：");
                    for (int i = 0; i < sweetStaples.size(); i++) {
                        answer.append(i == 0 ? "" : "、").append(sweetStaples.get(i).get("name"))
                                .append(" ¥").append(priceOf(sweetStaples.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
                    }
                }
            }
            answer.append("。");
            return answer.toString();
        }
        if (askDrink && !drinks.isEmpty()) {
            StringBuilder answer = new StringBuilder("本店饮料有：");
            for (int i = 0; i < drinks.size(); i++) {
                answer.append(i == 0 ? "" : "、").append(drinks.get(i).get("name"))
                        .append(" ¥").append(priceOf(drinks.get(i)).setScale(2, java.math.RoundingMode.HALF_UP));
            }
            answer.append("。");
            return answer.toString();
        }
        return null;
    }

    private static boolean isStapleName(String name) {
        return containsAnyStatic(name, "米饭", "馒头", "面条", "面", "粉", "粥", "饺子", "花卷", "饼");
    }

    private static boolean isDrinkName(String name) {
        return containsAnyStatic(name, "啤酒", "可乐", "雪碧", "王老吉", "北冰洋", "酸梅汤", "矿泉水", "饮料", "果汁");
    }

    private static boolean containsAnyStatic(String text, String... words) {
        if (text == null || words == null) {
            return false;
        }
        for (String word : words) {
            if (word != null && !word.isEmpty() && text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private String attributeAnswer(String message, List<Map<String, Object>> items) {
        // “辣不辣/辣吗”是在问某道菜的辣度，不是“不辣”筛选——字面上含“不辣”子串，必须先拦下
        boolean spicyQuestion = message.matches(".*(辣不辣|辣吗|辣么|够辣吗|会不会辣).*");
        Map<String, Object> named = namedItem(message, items);
        if (spicyQuestion) {
            if (named != null) {
                return singleDishAnswer(named);
            }
            return "菜单里没有\u300c" + nameQuery(message) + "\u300d这道菜，没法给出它的辣度。"
                        + spicyListAnswer(items);
        }
        String persona = personaOf(message);
        if (persona != null) {
            return personaAnswer(persona, items);
        }
        // 先处理"某道菜算不算油炸/辣不辣"：点名了具体菜品就按该菜的真实属性回答，别再走整店过滤
        if (named != null) {
            String rest = message.replace(String.valueOf(named.get("name")), "");
            if (isAboutDishProperty(rest)) {
                return singleDishAnswer(named);
            }
            if (isAboutPrice(rest)) {
                StringBuilder price = new StringBuilder();
                price.append(named.get("name")).append("\u7684\u4ef7\u683c\u662f \u00a5").append(named.get("price"));
                Object desc = named.get("description");
                if (desc != null && !String.valueOf(desc).trim().isEmpty()) {
                    price.append("\uff08").append(String.valueOf(desc).trim()).append("\uff09");
                }
                price.append("\u3002");
                return price.toString();
            }
        }
        if (message.contains("招牌") && !isAboutDishProperty(message)) {
            return signatureAnswer(items);
        }
        List<AttrFilter> filters = attrFilters(message);
        if (!filters.isEmpty()) {
            List<Map<String, Object>> matched = new ArrayList<>(items);
            for (AttrFilter filter : filters) {
                List<Map<String, Object>> next = new ArrayList<>();
                for (Map<String, Object> item : matched) {
                    if (filter.test(item)) {
                        next.add(item);
                    }
                }
                matched = next;
            }
            return attributeListAnswer(filters, matched, items);
        }
        return genericMenuAnswer(items);
    }

    /** 问题里点名的菜品：名称完全包含优先，其次取与菜品名的最长公共片段（≥3 字），避免"鱼"这种单字误配。 */
    /** 没有点名到具体菜品时，逐道给出辣度，而不是给“不辣清单”。 */
    private static String spicyListAnswer(List<Map<String, Object>> items) {
        StringBuilder sb = new StringBuilder("当前在售菜品的辣度如下：");
        int n = 0;
        for (Map<String, Object> item : items) {
            if (n >= 8) {
                break;
            }
            if (n > 0) {
                sb.append("；");
            }
            sb.append(item.get("name")).append("（").append(spicyText(intVal(item.get("spicyLevel")))).append("）");
            n++;
        }
        if (n == 0) {
            return "当前门店还没有可查询的菜品。";
        }
        sb.append("。想要某一道的具体口味，直接说菜名就行。");
        return sb.toString();
    }

    /** “适合小孩/老人/孕妇吃”这类问题没有标签数据，按清淡少辣挑并明确提示需门店确认。 */
    private static String personaOf(String message) {
        if (message.contains("小孩") || message.contains("孩子") || message.contains("宝宝") || message.contains("儿童")) {
            return "小孩";
        }
        if (message.contains("老人") || message.contains("长辈") || message.contains("爷爷") || message.contains("奶奶")) {
            return "老人";
        }
        if (message.contains("孕妇") || message.contains("怀孕")) {
            return "孕妇";
        }
        return null;
    }

    private static String personaAnswer(String persona, List<Map<String, Object>> items) {
        StringBuilder sb = new StringBuilder("菜单没有标注适用人群和过敏原，按清淡少辣给" + persona + "挑了几道：");
        int n = 0;
        for (Map<String, Object> item : items) {
            if (n >= 6) {
                break;
            }
            if (intVal(item.get("spicyLevel")) != 0 || intVal(item.get("isFried")) != 0) {
                continue;
            }
            if (n > 0) {
                sb.append("；");
            }
            sb.append(item.get("name")).append(" \u00a5").append(item.get("price"));
            n++;
        }
        if (n == 0) {
            return "当前门店没有清淡少辣的菜品适合" + persona + "，建议直接联系门店确认。";
        }
        sb.append("。给" + persona + "吃建议少油少盐，下单前最好再和门店确认一下。");
        return sb.toString();
    }

    private static Map<String, Object> namedItem(String message, List<Map<String, Object>> items) {
        Map<String, Object> best = null;
        int bestScore = 0;
        for (Map<String, Object> item : items) {
            Object name = item.get("name");
            if (name == null) {
                continue;
            }
            String text = String.valueOf(name).trim();
            if (text.length() < 2) {
                continue;
            }
            int score = 0;
            if (message.contains(text)) {
                score = 100 + text.length();
            } else {
                int common = longestCommonPart(message, text);
                if (common >= 3 && common * 2 >= text.length()) {
                    score = common;
                }
            }
            if (score > bestScore) {
                best = item;
                bestScore = score;
            }
        }
        return best;
    }

    private static int longestCommonPart(String a, String b) {
        int best = 0;
        for (int i = 0; i < a.length(); i++) {
            for (int j = 0; j < b.length(); j++) {
                int k = 0;
                while (i + k < a.length() && j + k < b.length() && a.charAt(i + k) == b.charAt(j + k)) {
                    k++;
                }
                if (k > best) {
                    best = k;
                }
            }
        }
        return best;
    }

    private static boolean isAboutDishProperty(String text) {
        return text.contains("炸") || text.contains("油") || text.contains("辣")
                || text.contains("蒸") || text.contains("煮") || text.contains("炖")
                || text.contains("煎") || text.contains("烤") || text.contains("炒")
                || text.contains("甜") || text.contains("酸") || text.contains("苦")
                || text.contains("咸") || text.contains("口味")
                || text.contains("做法") || text.contains("食材") || text.contains("原料")
                || text.contains("是不是") || text.contains("算不算") || text.contains("属于");
    }

    private static boolean isAboutPrice(String text) {
        return text.contains("\u591a\u5c11\u94b1") || text.contains("\u4ef7\u683c")
                || text.contains("\u51e0\u5757") || text.contains("\u8d35\u4e0d\u8d35");
    }

    private static List<Map<String, Object>> mentionedProducts(String answer, List<Map<String, Object>> items) {
        List<Map<String, Object>> shown = new ArrayList<>();
        if (answer == null || answer.isEmpty()) {
            return shown;
        }
        for (Map<String, Object> item : items) {
            Object name = item.get("name");
            if (name != null && answer.contains(String.valueOf(name))) {
                shown.add(item);
            }
        }
        return shown;
    }

    private static String tasteOf(Map<String, Object> item) {
        Object taste = item.get("taste");
        return taste == null ? "" : String.valueOf(taste);
    }

    private static String singleDishAnswer(Map<String, Object> item) {
        StringBuilder sb = new StringBuilder();
        sb.append(item.get("name")).append("\uff08\u00a5").append(item.get("price")).append("\uff09\uff1a");
        if (!tasteTokens(item).isEmpty()) {
            sb.append("\u53e3\u5473").append(String.join("", tasteTokens(item))).append("\uff0c");
        }
        sb.append("\u8fa3\u5ea6").append(spicyText(intVal(item.get("spicyLevel"))));
        Object method = item.get("cookingMethod");
        if (method == null || String.valueOf(method).trim().isEmpty()) {
            sb.append("\uff0c\u505a\u6cd5\u672a\u6807\u6ce8");
        } else {
            sb.append("\uff0c\u505a\u6cd5").append(String.valueOf(method).trim());
        }
        sb.append(intVal(item.get("isFried")) == 1
                ? "\uff0c\u5c5e\u4e8e\u6cb9\u70b8"
                : "\uff0c\u4e0d\u5c5e\u4e8e\u6cb9\u70b8");
        Object ingredients = item.get("ingredients");
        if (ingredients != null && !String.valueOf(ingredients).trim().isEmpty()) {
            sb.append("\uff0c\u98df\u6750").append(String.valueOf(ingredients).trim());
        }
        sb.append("\u3002");
        return sb.toString();
    }

    private void appendAttributeFacts(StringBuilder facts, Map<String, Object> item) {
        if (!tasteOf(item).isEmpty()) {
            facts.append("，口味").append(tasteOf(item));
        }
        Object spicy = item.get("spicyLevel");
        if (spicy != null) {
            facts.append("，辣度").append(spicyText(intVal(spicy)));
        }
        Object method = item.get("cookingMethod");
        if (method != null && !String.valueOf(method).trim().isEmpty()) {
            facts.append("，做法").append(method);
        }
        Object fried = item.get("isFried");
        if (fried != null && intVal(fried) == 1) {
            facts.append("，油炸");
        }
        Object ingredients = item.get("ingredients");
        if (ingredients != null && !String.valueOf(ingredients).trim().isEmpty()) {
            facts.append("，食材").append(ingredients);
        }
    }

    private static String spicyText(int level) {
        switch (level) {
            case 1:
                return "微辣";
            case 2:
                return "中辣";
            case 3:
                return "特辣";
            default:
                return "不辣";
        }
    }

    private static int intVal(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }

    private String attributeListAnswer(List<AttrFilter> filters, List<Map<String, Object>> matched,
                                       List<Map<String, Object>> all) {
        String storeName = all.isEmpty() ? null : String.valueOf(all.get(0).get("storeName"));
        String prefix = storeName == null || "null".equals(storeName) ? "" : "「" + storeName + "」";
        String label = labels(filters);
        if (!matched.isEmpty()) {
            return prefix + label + "的菜品有 " + matched.size() + " 道：" + summary(matched, 10) + "。";
        }
        List<Map<String, Object>> closest = new ArrayList<>();
        for (Map<String, Object> item : all) {
            for (AttrFilter filter : filters) {
                if (filter.test(item)) {
                    closest.add(item);
                    break;
                }
            }
        }
        StringBuilder sb = new StringBuilder(prefix);
        if (filters.size() == 1) {
            sb.append("没有").append(label).append("的菜");
        } else {
            sb.append("同时满足「").append(label).append("」的菜暂时没有");
        }
        if (!closest.isEmpty()) {
            sb.append("；最接近的是：").append(summary(closest, 6));
        }
        sb.append("。在售口味分布：").append(tasteDistribution(all)).append("。");
        return sb.toString();
    }

    private static String labels(List<AttrFilter> filters) {
        StringBuilder sb = new StringBuilder();
        for (AttrFilter filter : filters) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(filter.getLabel());
        }
        return sb.toString();
    }

    /** 没有可筛属性时的通用菜单回答：给口味分布和招牌，不再把整份菜单塞进模型上下文。 */
    private static String genericMenuAnswer(List<Map<String, Object>> items) {
        if (items.isEmpty()) {
            return "当前门店暂时没有在售菜品。";
        }
        return "当前门店在售 " + items.size() + " 道，口味分布：" + tasteDistribution(items) + "。在售代表："
                + summary(items, 6) + "；可以再问“不辣的菜”“有鱼吗”“3人100元不吃辣”更精确。";
    }

    /** 口味分布：多值标签按逗号拆开统计，让模型/用户直接看到"店里有什么口味"。 */
    private static String tasteDistribution(List<Map<String, Object>> items) {
        java.util.LinkedHashMap<String, Integer> counter = new java.util.LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            for (String token : tasteTokens(item)) {
                counter.merge(token, 1, Integer::sum);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : counter.entrySet()) {
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(entry.getKey()).append(" ").append(entry.getValue());
        }
        return sb.length() == 0 ? "暂无口味标注" : sb.toString();
    }

    private static String summary(List<Map<String, Object>> items, int limit) {
        StringBuilder sb = new StringBuilder();
        int count = Math.min(limit, items.size());
        for (int i = 0; i < count; i++) {
            Map<String, Object> item = items.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append(item.get("name")).append(" ¥").append(item.get("price"));
        }
        if (items.size() > count) {
            sb.append("等");
        }
        return sb.toString();
    }

    /** 属性过滤器：label 用于回答文案，test 用于按结构化字段筛选。 */
    /** “推荐招牌菜”：菜品没有销量字段，按在售代表给一组招牌推荐。 */
    private static String signatureAnswer(List<Map<String, Object>> items) {
        StringBuilder sb = new StringBuilder("招牌菜推荐：");
        int n = 0;
        for (Map<String, Object> item : items) {
            if (n >= 6) {
                break;
            }
            if (n > 0) {
                sb.append("；");
            }
            sb.append(item.get("name")).append(" \u00a5").append(item.get("price"));
            n++;
        }
        if (n == 0) {
            return "当前门店还没有可推荐的招牌菜。";
        }
        sb.append("。想按人数和预算配一桌，直接说“3人100元不吃辣”。");
        return sb.toString();
    }

    private static final class AttrFilter {
        private final String label;
        private final java.util.function.Predicate<Map<String, Object>> test;

        private AttrFilter(String label, java.util.function.Predicate<Map<String, Object>> test) {
            this.label = label;
            this.test = test;
        }

        String getLabel() {
            return label;
        }

        boolean test(Map<String, Object> item) {
            return test.test(item);
        }
    }

    private static final java.util.Set<String> LIGHT_METHODS =
            new java.util.HashSet<>(java.util.Arrays.asList("蒸", "煮", "炖", "灼", "炒", "拌", "饮"));

    private static final String MEAT_CHARS = "鱼肉鸡虾蟹牛猪羊蛙鱿贝螺";

    /** 口味字段支持多值（如"酸,甜"），按分隔符拆成标签集合。 */
    private static List<String> tasteTokens(Map<String, Object> item) {
        List<String> tokens = new ArrayList<>();
        String taste = tasteOf(item).trim();
        if (taste.isEmpty()) {
            return tokens;
        }
        for (String token : taste.split("[,，、/\\s]+")) {
            String value = token.trim();
            if (!value.isEmpty() && !tokens.contains(value)) {
                tokens.add(value);
            }
        }
        return tokens;
    }

    private static boolean hasTaste(Map<String, Object> item, String value) {
        for (String token : tasteTokens(item)) {
            if (token.contains(value)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把问题拆成多个属性条件（AND）：支持"又酸又甜还带点辣"这种复合口味，
     * 也支持"辣的 + 油炸 + 不辣"等组合；返回空列表表示没有可筛属性。
     */
    private static List<AttrFilter> attrFilters(String message) {
        List<AttrFilter> filters = new ArrayList<>();
        if (message == null || message.isEmpty()) {
            return filters;
        }
        boolean noSpicy = message.contains("不辣") || message.contains("不吃辣");
        if (noSpicy) {
            filters.add(new AttrFilter("不辣", item -> intVal(item.get("spicyLevel")) == 0));
        } else if (message.contains("特辣") || message.contains("重辣") || message.contains("变态辣")) {
            filters.add(new AttrFilter("特辣", item -> intVal(item.get("spicyLevel")) >= 3));
        } else if (message.contains("中辣")) {
            filters.add(new AttrFilter("中辣", item -> intVal(item.get("spicyLevel")) >= 2));
        } else if (message.contains("微辣")) {
            filters.add(new AttrFilter("微辣", item -> intVal(item.get("spicyLevel")) == 1));
        }
        if (message.contains("油炸") || message.contains("炸物") || message.contains("炸的") || message.contains("炸类")) {
            filters.add(new AttrFilter("油炸", item -> intVal(item.get("isFried")) == 1));
        }
        for (String method : new String[]{"清蒸", "清炒", "红烧", "水煮", "凉拌", "烤"}) {
            if (message.contains(method)) {
                filters.add(new AttrFilter(method, item -> String.valueOf(item.get("cookingMethod")).contains(method)
                        || String.valueOf(item.get("name")).contains(method)));
            }
        }
        if (message.contains("清淡")) {
            filters.add(new AttrFilter("清淡", item -> intVal(item.get("spicyLevel")) == 0
                    && intVal(item.get("isFried")) == 0
                    && LIGHT_METHODS.contains(String.valueOf(item.get("cookingMethod")))));
        }
        // 酸甜 = 酸 + 甜 同时成立；同时要甜和酸时必须合并成一个“酸甜”条件，
        // 否则“甜口（排除酸甜）”和“酸口”取交集永远为空
        boolean wantsSweet = message.contains("甜");
        boolean wantsSour = message.contains("酸") && !message.contains("酸菜");
        if (message.contains("酸甜") || message.contains("开胃") || (wantsSweet && wantsSour)) {
            filters.add(new AttrFilter("酸甜", item -> hasTaste(item, "酸") && hasTaste(item, "甜")));
        } else {
            if (wantsSweet) {
                filters.add(new AttrFilter("甜口", item -> hasTaste(item, "甜") && !hasTaste(item, "酸")));
            }
            if (message.contains("酸口") || message.contains("酸的") || message.contains("酸辣") || message.contains("酸吗") || wantsSour) {
                filters.add(new AttrFilter("酸口", item -> hasTaste(item, "酸")));
            }
        }
        if (message.contains("苦瓜") || message.contains("苦的") || message.contains("苦味") || message.contains("苦吗")) {
            filters.add(new AttrFilter("苦味", item -> hasTaste(item, "苦")));
        }
        if (message.contains("咸鲜") || message.contains("咸口")) {
            filters.add(new AttrFilter("咸鲜", item -> hasTaste(item, "咸")));
        }
        if (!noSpicy && (message.contains("带点辣") || message.contains("爱吃辣") || message.contains("辣口"))) {
            filters.add(new AttrFilter("辣", item -> intVal(item.get("spicyLevel")) > 0 || hasTaste(item, "辣")));
        }
        for (String method : new String[]{"清蒸", "蒸", "烤", "煎", "炖", "煮", "炒", "凉拌"}) {
            if (message.contains(method + "的") || message.contains(method + "菜") || message.contains(method + "类")) {
                String target = "凉拌".equals(method) ? "拌" : method;
                filters.add(new AttrFilter(target, item -> target.equals(String.valueOf(item.get("cookingMethod"))) || String.valueOf(item.get("name")).contains(target)));
                break;
            }
        }
        if (message.contains("素")) {
            filters.add(new AttrFilter("素", item -> {
                String ingredients = String.valueOf(item.get("ingredients"));
                String name = String.valueOf(item.get("name"));
                for (char ch : MEAT_CHARS.toCharArray()) {
                    if (ingredients.contains(String.valueOf(ch)) || name.contains(String.valueOf(ch))) {
                        return false;
                    }
                }
                return true;
            }));
        }
        return filters;
    }
}
