package com.sky.service;

import com.sky.entity.Dish;
import com.sky.entity.Store;
import com.sky.mapper.DishMapper;
import com.sky.mapper.StoreAliasMapper;
import com.sky.mapper.StoreMapper;
import com.sky.mapper.StoreQueryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 门店名称解析与公开信息查询。给 AI 工具和 H5 共用。
 */
@Service
@RequiredArgsConstructor
public class StoreQueryService {

    private final StoreMapper storeMapper;
    private final StoreAliasMapper storeAliasMapper;
    private final StoreQueryMapper storeQueryMapper;
    private final DishMapper dishMapper;

    public Store resolve(String message) {
        if (message == null || message.isEmpty()) {
            return null;
        }
        for (var alias : storeAliasMapper.listAll()) {
            if (message.contains(alias.getAlias())) {
                Store store = storeMapper.getById(alias.getStoreId());
                if (store != null && store.getStatus() != null && store.getStatus() == 1) {
                    return store;
                }
            }
        }
        return null;
    }

    public Store getById(Long storeId) {
        Store store = storeMapper.getById(storeId);
        if (store == null || store.getStatus() == null || store.getStatus() != 1) {
            throw new IllegalArgumentException("门店不存在或已停用");
        }
        return store;
    }

    /** 当前请求门店，不依赖用户是否说出门店别名。 */
    public Store currentStore(Long storeId) {
        if (storeId == null) {
            throw new IllegalArgumentException("\u7f3a\u5c11\u5f53\u524d\u95e8\u5e97\u4e0a\u4e0b\u6587");
        }
        return getById(storeId);
    }

    public Map<String, Object> storeInfo(Long storeId) {
        Store store = currentStore(storeId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("storeId", store.getId());
        out.put("storeName", store.getName());
        out.put("address", store.getAddress());
        out.put("phone", store.getPhone());
        out.put("openTime", store.getOpenTime());
        out.put("closeTime", store.getCloseTime());
        out.put("deliveryFee", store.getDeliveryFee());
        out.put("minDeliveryAmount", store.getMinDeliveryAmount());
        return out;
    }

    public String storeInfoAnswer(Long storeId) {
        Store store = currentStore(storeId);
        return store.getName() + "\uff1a" + (store.getAddress() == null ? "" : store.getAddress())
                + "\uff1b\u8425\u4e1a\u65f6\u95f4 " + store.getOpenTime() + "-" + store.getCloseTime()
                + "\uff1b\u914d\u9001\u8d39 \u00a5" + store.getDeliveryFee()
                + "\uff1b\u8d77\u9001 \u00a5" + store.getMinDeliveryAmount() + "\u3002";
    }

    public String attributionAnswer(Long lastStoreId, Long currentStoreId) {
        Store store = currentStore(lastStoreId != null ? lastStoreId : currentStoreId);
        return "\u8fd9\u4e9b\u83dc\u54c1\u5c5e\u4e8e\u300c" + store.getName() + "\u300d\uff08storeId=" + store.getId()
                + "\uff09\uff0c\u5730\u5740\uff1a" + store.getAddress() + "\u3002";
    }

    public List<Store> search(String keyword) {
        List<Store> all = storeMapper.listActive();
        if (keyword == null || keyword.isBlank()) {
            return all;
        }
        List<Store> hit = new ArrayList<>();
        for (Store store : all) {
            if (store.getName().contains(keyword) || (store.getAddress() != null && store.getAddress().contains(keyword))) {
                hit.add(store);
            }
        }
        return hit;
    }

    public List<Map<String, Object>> menu(Long storeId, String keyword, Double maxPrice) {
        Dish query = new Dish();
        query.setStoreId(storeId);
        query.setStatus(1);
        List<Dish> dishes = dishMapper.list(query);
        Store store = storeMapper.getById(storeId);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Dish dish : dishes) {
            if (maxPrice != null && dish.getPrice() != null && dish.getPrice().compareTo(BigDecimal.valueOf(maxPrice)) > 0) {
                continue;
            }
            if (keyword != null && !keyword.isBlank()
                    && !dish.getName().contains(keyword)
                    && (dish.getDescription() == null || !dish.getDescription().contains(keyword))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", dish.getId());
            item.put("name", dish.getName());
            item.put("price", dish.getPrice());
            item.put("image", dish.getImage());
            item.put("description", dish.getDescription());
            // 结构化属性：属性类问题按字段过滤，不再让模型从菜名猜。
            item.put("spicyLevel", dish.getSpicyLevel());
            item.put("cookingMethod", dish.getCookingMethod());
            item.put("isFried", dish.getIsFried());
            item.put("ingredients", dish.getIngredients());
            item.put("taste", dish.getTaste());
            item.put("type", "dish");
            item.put("storeId", storeId);
            item.put("storeName", store == null ? null : store.getName());
            items.add(item);
            if (items.size() >= 50) {
                break;
            }
        }
        return items;
    }

    /**
     * 去掉消息里的门店名/品牌名/别名（当前门店或全部门店别名），只留下真正的问题。
     * 门店名称与别名从 store/store_alias 动态读取，避免换店后仍残留旧品牌文案。
     */
    public String stripStoreReference(String message) {
        if (message == null) {
            return "";
        }
        String text = message;
        try {
            List<Store> stores = new ArrayList<>(storeMapper.listActive());
            stores.sort((a, b) -> Integer.compare(
                    b.getName() == null ? 0 : b.getName().length(),
                    a.getName() == null ? 0 : a.getName().length()));
            for (Store store : stores) {
                String name = store.getName();
                if (name != null && name.length() >= 2) {
                    text = text.replace(name, "");
                }
            }
            var aliases = new ArrayList<>(storeAliasMapper.listAll());
            aliases.sort((a, b) -> Integer.compare(
                    b.getAlias() == null ? 0 : b.getAlias().length(),
                    a.getAlias() == null ? 0 : a.getAlias().length()));
            for (var alias : aliases) {
                String value = alias.getAlias();
                if (value != null && value.length() >= 2) {
                    text = text.replace(value, "");
                }
            }
        } catch (Exception ignored) {
            // 门店别名查询失败不影响主流程
        }
        text = text.replace("真香小馆", "").replace("真香外卖", "");
        text = text.replace("当前店面", "").replace("当前门店", "")
                .replace("本店", "").replace("这家店", "").replace("本门店", "");
        return text.trim();
    }

    public List<Map<String, Object>> promotions(Long storeId) {
        return storeQueryMapper.listPromotions(storeId);
    }

    /**
     * 门店事实优先：配送费/起送价/营业时间/电话，直接读 store 表，
     * 不让通用知识库的“配送费 6 元”覆盖当前店配置。
     */
    public String currentStoreFactAnswer(Long storeId, String message) {
        if (message == null || storeId == null) {
            return null;
        }
        Store store = currentStore(storeId);
        if (containsAny(message, "配送费", "配送多少钱", "配送得多少钱", "配送要多少钱", "配送费多少", "运费", "配送贵不贵")) {
            return store.getName() + "：配送费 ¥" + (store.getDeliveryFee() == null ? "0" : store.getDeliveryFee())
                    + "，起送 ¥" + (store.getMinDeliveryAmount() == null ? "0" : store.getMinDeliveryAmount()) + "。";
        }
        if (containsAny(message, "起送", "最低多少", "多少钱起送")) {
            return store.getName() + "：起送 ¥" + (store.getMinDeliveryAmount() == null ? "0" : store.getMinDeliveryAmount())
                    + "，配送费 ¥" + (store.getDeliveryFee() == null ? "0" : store.getDeliveryFee()) + "。";
        }
        if (containsAny(message, "营业时间", "几点开门", "几点关门", "营业到")) {
            String open = store.getOpenTime() == null ? "-" :
                    store.getOpenTime().format(DateTimeFormatter.ofPattern("HH:mm"));
            String close = store.getCloseTime() == null ? "-" :
                    store.getCloseTime().format(DateTimeFormatter.ofPattern("HH:mm"));
            return store.getName() + "：营业时间 " + open + "-" + close + "。";
        }
        if (containsAny(message, "电话", "联系电话", "商家电话")) {
            return store.getName() + "：电话 " + safe(store.getPhone()) + "。";
        }
        return null;
    }

    public Map<String, Object> tryAnswer(String message) {
        return tryAnswer(message, null);
    }

    public Map<String, Object> tryAnswer(String message, List<com.sky.entity.AiMessage> history) {
        if (containsAny(message, "订单", "退款", "取消", "购物车", "催单")) {
            return null;
        }
        Store store = resolve(message);
        if (store == null) {
            return null;
        }
        boolean menuFollowUp = hasMenuContext(history);
        boolean asksInfo = containsAny(message, "在哪", "地址", "电话", "营业", "几点", "配送费", "起送", "位置");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("store", store);
        result.put("storeId", store.getId());
        result.put("storeName", store.getName());
        result.put("intent", "store");
        List<Map<String, Object>> traces = new ArrayList<>();
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("name", "storeQuery");
        trace.put("args", Map.of("keyword", store.getName()));
        trace.put("status", "SUCCESS");

        if (containsAny(message, "菜", "推荐", "有什么", "吃什么", "菜单")
                || (menuFollowUp && !asksInfo)) {
            List<Map<String, Object>> items = menu(store.getId(), null, null);
            result.put("products", items);
            StringBuilder answer = new StringBuilder(store.getName() + "当前在售：");
            for (int i = 0; i < items.size(); i++) {
                Map<String, Object> item = items.get(i);
                answer.append(i == 0 ? "" : "；").append(item.get("name")).append(" ¥").append(item.get("price"));
            }
            answer.append("。需要我按人数和预算配一桌吗？");
            result.put("answer", answer.toString());
            trace.put("result", Map.of("type", "menu", "count", items.size()));
        } else if (containsAny(message, "优惠", "券", "活动", "促销")) {
            List<Map<String, Object>> promotions = storeQueryMapper.listPromotions(store.getId());
            result.put("promotions", promotions);
            result.put("answer", store.getName() + "当前有 " + promotions.size() + " 个门店活动，可在优惠券页查看。");
            trace.put("result", Map.of("type", "promotion", "count", promotions.size()));
        } else {
            String open = store.getOpenTime() == null ? "-" :
                    store.getOpenTime().format(DateTimeFormatter.ofPattern("HH:mm"));
            String close = store.getCloseTime() == null ? "-" :
                    store.getCloseTime().format(DateTimeFormatter.ofPattern("HH:mm"));
            result.put("answer", store.getName() + "：地址 " + safe(store.getAddress())
                    + "；营业时间 " + open + "-" + close
                    + "；电话 " + safe(store.getPhone())
                    + "；配送费 ¥" + (store.getDeliveryFee() == null ? "0" : store.getDeliveryFee())
                    + "；起送 ¥" + (store.getMinDeliveryAmount() == null ? "0" : store.getMinDeliveryAmount()) + "。");
            trace.put("result", Map.of("type", "info"));
        }
        traces.add(trace);
        result.put("traces", traces);
        result.put("sources", List.of());
        return result;
    }

    private boolean hasMenuContext(List<com.sky.entity.AiMessage> history) {
        if (history == null || history.isEmpty()) {
            return false;
        }
        for (int i = history.size() - 1; i >= Math.max(0, history.size() - 4); i--) {
            com.sky.entity.AiMessage m = history.get(i);
            if ("assistant".equals(m.getRole()) && m.getContent() != null) {
                String text = m.getContent();
                if (text.contains("当前在售") || text.contains("菜品") || text.contains("推荐菜")) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private String safe(String value) {
        return value == null ? "-" : value;
    }
}
