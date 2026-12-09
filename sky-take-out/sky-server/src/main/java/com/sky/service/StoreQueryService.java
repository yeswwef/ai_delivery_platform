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
            item.put("type", "dish");
            item.put("storeId", storeId);
            items.add(item);
            if (items.size() >= 6) {
                break;
            }
        }
        return items;
    }

    public List<Map<String, Object>> promotions(Long storeId) {
        return storeQueryMapper.listPromotions(storeId);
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
