package com.sky.service;

import com.sky.dto.AiCartAddDTO;
import com.sky.dto.AiChatDTO;
import com.sky.entity.AiMessage;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public interface AiService {
    Map<String, Object> chat(Long userId, AiChatDTO dto);

    /**
     * 通用问题走 Spring AI 原生流式；delta 实时回调，返回 meta（conversationId/runId/traces）。
     */
    Map<String, Object> streamGeneral(Long userId, AiChatDTO dto, Consumer<String> onDelta);

    Map<String, Object> addCart(Long userId, AiCartAddDTO dto);

    Map<String, Object> submitOrder(Long userId, String remark);

    /**
     * 只读预览：购物车商品、地址、金额；不创建订单。
     */
    Map<String, Object> previewOrder(Long userId);

    void feedback(Long userId, Long runId, Long conversationId, String rating, String comment);

    List<AiMessage> history(Long userId, Long conversationId, Long storeId);

    /**
     * 当前用户的 AI 会话列表（按更新时间倒序，最多 50 条）。
     */
    List<Map<String, Object>> conversations(Long userId, Long storeId);

    /**
     * 是否是"只报一个门店名"的短句：这类消息可能是在补槽上一轮的菜单问题，
     * 必须走同步路由（chatWithRouter）而不是通用流式，否则会丢掉续答上下文。
     */
    boolean isStoreNameOnly(String message);
}
