package com.sky.ai.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.agent.tool.CartTool;
import com.sky.ai.agent.tool.ComboTool;
import com.sky.ai.agent.tool.MenuTool;
import com.sky.ai.agent.tool.OrderTool;
import com.sky.ai.workflow.WorkflowToolGuard;
import com.sky.ai.rag.RagHit;
import com.sky.ai.rag.RagRetriever;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Spring AI Tool Calling 适配层。
 * 底层仍复用原有的 MenuTool/ComboTool/CartTool/OrderTool，
 * 这样菜单、购物车、订单的数据口径不会因为换框架而变化。
 */
@Component
public class SpringAiTools {

    @Autowired
    private MenuTool menuTool;
    @Autowired
    private ComboTool comboTool;
    @Autowired
    private CartTool cartTool;
    @Autowired
    private OrderTool orderTool;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private com.sky.service.StoreQueryService storeQueryService;
    @Autowired(required = false)
    private WorkflowToolGuard workflowToolGuard;
    @Autowired
    private RagRetriever ragRetriever;

    private static final ThreadLocal<Collected> COLLECTED =
            ThreadLocal.withInitial(Collected::new);

    public static void reset() {
        COLLECTED.set(new Collected());
    }

    public static Collected collected() {
        return COLLECTED.get();
    }

    public static void clear() {
        COLLECTED.remove();
    }

    private Long userId(ToolContext context) {
        if (context == null || context.getContext() == null) {
            return 0L;
        }
        Object value = context.getContext().get("userId");
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return 0L;
        }
    }

    private Long ctxStoreId(ToolContext context) {
        if (context == null || context.getContext() == null) {
            return com.sky.context.BaseContext.getStoreId();
        }
        Object value = context.getContext().get("storeId");
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return value == null ? com.sky.context.BaseContext.getStoreId()
                    : Long.parseLong(String.valueOf(value));
        } catch (Exception e) {
            return com.sky.context.BaseContext.getStoreId();
        }
    }

    private String role(ToolContext context) {
        if (context == null || context.getContext() == null) {
            return null;
        }
        Object value = context.getContext().get("role");
        return value == null ? null : String.valueOf(value);
    }

    private void guard(String tool, ToolContext context, java.util.Map<String, Object> args) {
        if (workflowToolGuard != null) {
            workflowToolGuard.assertAllowed(role(context), tool, userId(context), ctxStoreId(context), args);
        }
    }

    @Tool(name = "searchMenu", description = "按关键词/最高价格/是否吃辣查询真实在售菜品，价格库存以数据库为准")
    public Map<String, Object> searchMenu(
            @ToolParam(description = "菜名或口味关键词，可为空", required = false) String keyword,
            @ToolParam(description = "最高单价，可为空", required = false) Double maxPrice,
            @ToolParam(description = "true 表示想吃辣，false 表示不吃辣，可为空", required = false) Boolean spicy,
            ToolContext context) {
        long start = System.currentTimeMillis();
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("keyword", keyword);
        args.put("maxPrice", maxPrice);
        args.put("spicy", spicy);
        guard("searchMenu", context, args);
        Map<String, Object> result = menuTool.execute(userId(context), ctxStoreId(context), args);
        collectProducts(result, context);
        collectTrace("searchMenu", args, result, start, context);
        return result;
    }

    @Tool(name = "recommendCombo", description = "按人数、总预算、是否吃辣推荐一桌菜，返回真实菜品和合计金额")
    public Map<String, Object> recommendCombo(
            @ToolParam(description = "用餐人数", required = false) Integer people,
            @ToolParam(description = "总预算，单位元", required = false) Double budget,
            @ToolParam(description = "true 吃辣，false 不吃辣，可为空", required = false) Boolean spicy,
            @ToolParam(description = "口味/菜系关键词，可为空", required = false) String keyword,
            ToolContext context) {
        long start = System.currentTimeMillis();
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("people", people);
        args.put("budget", budget);
        args.put("spicy", spicy);
        args.put("keyword", keyword);
        guard("recommendCombo", context, args);
        Map<String, Object> result = comboTool.execute(userId(context), ctxStoreId(context), args);
        collectProducts(result, context);
        collectTrace("recommendCombo", args, result, start, context);
        return result;
    }

    @Tool(name = "getCart", description = "查看当前用户购物车里的商品、件数和金额")
    public Map<String, Object> getCart(ToolContext context) {
        long start = System.currentTimeMillis();
        Map<String, Object> args = new LinkedHashMap<>();
        guard("getCart", context, args);
        Map<String, Object> result = cartTool.execute(userId(context), new LinkedHashMap<>());
        collector(context).cart = result;
        collectTrace("getCart", args, result, start, context);
        return result;
    }

    @Tool(name = "searchPolicy", description = "按问题检索退款/优惠券/发票/售后/门店政策条款，返回可引用的知识块")
    public Map<String, Object> searchPolicy(
            @ToolParam(description = "政策问题或关键词") String query,
            @ToolParam(description = "返回条数，1-5，可为空", required = false) Integer topK,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("query", query);
        args.put("topK", topK);
        guard("searchPolicy", context, args);
        int limit = topK == null ? 3 : Math.max(1, Math.min(5, topK));
        List<Map<String, Object>> chunks = new ArrayList<>();
        for (RagHit hit : ragRetriever.search(query, limit, ctxStoreId(context))) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", hit.getChunk().getId());
            item.put("title", hit.getChunk().getTitle());
            item.put("content", hit.getChunk().getContent());
            item.put("keywords", hit.getChunk().getKeywords());
            item.put("storeId", hit.getChunk().getStoreId());
            item.put("docId", hit.getChunk().getDocId());
            chunks.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("query", query);
        result.put("chunks", chunks);
        return result;
    }

    @Tool(name = "getLatestOrder", description = "查询当前用户最近一笔订单的状态、金额和订单号")
    public Map<String, Object> getLatestOrder(ToolContext context) {
        long start = System.currentTimeMillis();
        Map<String, Object> args = new LinkedHashMap<>();
        guard("getLatestOrder", context, args);
        Map<String, Object> result = orderTool.execute(userId(context), new LinkedHashMap<>());
        Object order = result.get("order");
        if (order instanceof Map) {
            collector(context).order = (Map<String, Object>) order;
        }
        collectTrace("getLatestOrder", args, result, start, context);
        return result;
    }

    @Tool(name = "findStores", description = "按门店名/别名/地址关键词查询门店，返回门店ID、名称、地址、营业状态")
    public List<Map<String, Object>> findStores(
            @ToolParam(description = "门店名/别名/地址关键词", required = false) String keyword,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("keyword", keyword);
        guard("findStores", context, args);
        List<Map<String, Object>> result = new ArrayList<>();
        for (com.sky.entity.Store store : storeQueryService.search(keyword)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("storeId", store.getId());
            item.put("name", store.getName());
            item.put("address", store.getAddress());
            item.put("status", store.getStatus());
            result.add(item);
        }
        return result;
    }

    @Tool(name = "getStoreInfo", description = "查询指定门店的地址、电话、营业时间、配送费和起送价")
    public Map<String, Object> getStoreInfo(
            @ToolParam(description = "门店ID") Long storeId,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", storeId);
        guard("getStoreInfo", context, args);
        com.sky.entity.Store store = storeQueryService.getById(storeId);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("storeId", store.getId());
        item.put("name", store.getName());
        item.put("address", store.getAddress());
        item.put("phone", store.getPhone());
        item.put("openTime", store.getOpenTime());
        item.put("closeTime", store.getCloseTime());
        item.put("deliveryFee", store.getDeliveryFee());
        item.put("minDeliveryAmount", store.getMinDeliveryAmount());
        return item;
    }

    @Tool(name = "getStoreMenu", description = "查询指定门店在售菜品，返回菜名、价格、图片和描述")
    public List<Map<String, Object>> getStoreMenu(
            @ToolParam(description = "门店ID") Long storeId,
            @ToolParam(description = "菜名关键词，可为空", required = false) String keyword,
            @ToolParam(description = "最高单价，可为空", required = false) Double maxPrice,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", storeId);
        args.put("keyword", keyword);
        args.put("maxPrice", maxPrice);
        guard("getStoreMenu", context, args);
        return storeQueryService.menu(storeId, keyword, maxPrice);
    }

    @Tool(name = "getStorePromotion", description = "查询指定门店当前有效的优惠活动")
    public List<Map<String, Object>> getStorePromotion(
            @ToolParam(description = "门店ID") Long storeId,
            ToolContext context) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", storeId);
        guard("getStorePromotion", context, args);
        return storeQueryService.promotions(storeId);
    }

    private void collectProducts(Map<String, Object> result, ToolContext context) {
        if (result == null) {
            return;
        }
        Object items = result.get("items");
        if (items instanceof List) {
            List<Map<String, Object>> list = (List<Map<String, Object>>) items;
            collector(context).products.addAll(list);
        }
    }

    private Collected collector(ToolContext context) {
        if (context != null && context.getContext() != null) {
            Object value = context.getContext().get("collector");
            if (value instanceof Collected) {
                return (Collected) value;
            }
        }
        return COLLECTED.get();
    }

    private void collectTrace(String name, Map<String, Object> args, Map<String, Object> result, long start, ToolContext context) {
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("name", name);
        trace.put("args", args);
        trace.put("result", result);
        trace.put("status", "SUCCESS");
        trace.put("latencyMs", System.currentTimeMillis() - start);
        collector(context).traces.add(trace);
    }

    public String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    public static class Collected {
        public final List<Map<String, Object>> products = new CopyOnWriteArrayList<>();
        public final List<Map<String, Object>> traces = new CopyOnWriteArrayList<>();
        public Map<String, Object> cart;
        public Map<String, Object> order;
    }
}
