package com.sky.ai.intent;

import com.sky.ai.LlmClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轻量意图分类器：优先让模型输出一个固定标签，失败/超时/低置信度时由调用方回退规则。
 * 注意：这里不做业务判断，只做“这句话大概属于哪类问题”的分类。
 */
@Slf4j
@Component
public class IntentClassifier {

    private static final Set<String> LABELS = new HashSet<>(Arrays.asList(
            "IDENTITY", "GREETING", "COMBO", "MENU", "ORDER_STATUS", "ORDER_DETAIL",
            "CART", "ADD_ITEM", "PLACE_ORDER", "FAQ", "AFTER_SALE", "FOLLOW_UP",
            "META", "COMPLEX", "GENERAL"
    ));

    private static final long TTL_MS = 5 * 60 * 1000L;
    private static final int MAX_CACHE = 500;

    private final LlmClient llmClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public IntentClassifier(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    /**
     * 返回固定标签；失败返回 UNKNOWN，调用方继续用规则。
     */
    public String classify(String message) {
        if (message == null || message.trim().isEmpty()) {
            return "UNKNOWN";
        }
        String key = message.trim();
        CacheEntry cached = cache.get(key);
        if (cached != null && cached.expireAt > System.currentTimeMillis()) {
            return cached.label;
        }
        String label = "UNKNOWN";
        if (llmClient.enabled()) {
            try {
                String raw = llmClient.chat(
                        "你是外卖 AI 的意图分类器。只输出一个英文标签，不要解释。\n"
                                + "可选标签：IDENTITY, GREETING, COMBO, MENU, ORDER_STATUS, ORDER_DETAIL, "
                                + "CART, ADD_ITEM, PLACE_ORDER, FAQ, AFTER_SALE, FOLLOW_UP, META, COMPLEX, GENERAL。\n"
                                + "规则：问模型身份=IDENTITY；打招呼=GREETING；按人数预算配餐=COMBO；"
                                + "问菜单/推荐菜=MENU；查订单状态=ORDER_STATUS；问某订单里的菜=ORDER_DETAIL；"
                                + "问购物车=CART；要加菜=ADD_ITEM；要下单=PLACE_ORDER；配送/退款/发票/券规则=FAQ；"
                                + "投诉/退款/售后=AFTER_SALE；指代上一轮=FOLLOW_UP；"
                                + "问系统自己有几个角色/怎么工作/架构=META；"
                                + "同时涉及两个以上业务域（如查订单+判断退款+取消）或要求综合分析=COMPLEX；其他=GENERAL。",
                        key);
                label = parse(raw);
            } catch (Exception e) {
                log.warn("intent classify failed: {}", e.getMessage());
            }
        }
        if (cache.size() > MAX_CACHE) {
            cache.clear();
        }
        cache.put(key, new CacheEntry(label, System.currentTimeMillis() + TTL_MS));
        return label;
    }

    private String parse(String raw) {
        if (raw == null) {
            return "UNKNOWN";
        }
        String upper = raw.toUpperCase();
        for (String label : LABELS) {
            if (upper.contains(label)) {
                return label;
            }
        }
        return "UNKNOWN";
    }

    private static class CacheEntry {
        private final String label;
        private final long expireAt;

        private CacheEntry(String label, long expireAt) {
            this.label = label;
            this.expireAt = expireAt;
        }
    }
}
