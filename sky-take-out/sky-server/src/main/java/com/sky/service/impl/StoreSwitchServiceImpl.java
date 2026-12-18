package com.sky.service.impl;

import com.sky.dto.AiStoreSwitchDTO;
import com.sky.entity.AiConversation;
import com.sky.entity.ShoppingCart;
import com.sky.entity.Store;
import com.sky.mapper.AiMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.StoreQueryService;
import com.sky.service.StoreSwitchService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StoreSwitchServiceImpl implements StoreSwitchService {

    private final AiMapper aiMapper;
    private final ShoppingCartMapper shoppingCartMapper;
    private final StoreQueryService storeQueryService;

    @Override
    @Transactional
    public Map<String, Object> switchStore(Long userId, AiStoreSwitchDTO dto) {
        if (dto == null || dto.getStoreId() == null || dto.getConversationId() == null) {
            throw new IllegalArgumentException("缺少门店或会话参数");
        }
        Store target = storeQueryService.getById(dto.getStoreId());
        AiConversation conversation = aiMapper.getConversationAnyStore(dto.getConversationId(), userId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在");
        }
        Long oldStoreId = conversation.getStoreId();
        Store old = oldStoreId == null ? null : storeQueryService.getById(oldStoreId);

        ShoppingCart query = new ShoppingCart();
        query.setUserId(userId);
        query.setStoreId(oldStoreId);
        List<ShoppingCart> oldCart = shoppingCartMapper.list(query);
        int cartCount = oldCart == null ? 0 : oldCart.size();

        if (!Boolean.TRUE.equals(dto.getConfirm())) {
            Map<String, Object> need = new LinkedHashMap<>();
            need.put("switched", false);
            need.put("needConfirm", true);
            need.put("oldStoreId", oldStoreId);
            need.put("oldStoreName", old == null ? null : old.getName());
            need.put("storeId", target.getId());
            need.put("storeName", target.getName());
            need.put("clearedCartCount", cartCount);
            need.put("message", "切换门店会清空当前购物车，请确认");
            return need;
        }

        if (oldStoreId != null) {
            shoppingCartMapper.deleteByUserAndStore(userId, oldStoreId);
        }
        aiMapper.updateConversationStore(dto.getConversationId(), userId, target.getId());
        aiMapper.saveSlot(dto.getConversationId(), "lastStoreId", String.valueOf(target.getId()));
        aiMapper.saveSlot(dto.getConversationId(), "lastProducts", "[]");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("switched", true);
        result.put("oldStoreId", oldStoreId);
        result.put("oldStoreName", old == null ? null : old.getName());
        result.put("storeId", target.getId());
        result.put("storeName", target.getName());
        result.put("clearedCartCount", cartCount);
        result.put("store", storeQueryService.storeInfo(target.getId()));
        result.put("cart", Map.of("count", 0, "total", 0, "items", new ArrayList<>()));
        result.put("message", "已切换到 " + target.getName() + "，原购物车已清空");
        return result;
    }
}
