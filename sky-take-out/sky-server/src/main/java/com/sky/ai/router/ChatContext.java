package com.sky.ai.router;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class ChatContext {
    private Long userId;
    private Long storeId;
    private Long conversationId;
    private String message;
    /** 上一轮展示菜品所属门店 */
    private Long lastStoreId;
    /** 上一轮展示菜品，用于“这些菜是哪家店”的追问 */
    private List<Map<String, Object>> lastProducts;
    /** 最近对话（role/content），供 Router 做追问继承 */
    private List<Map<String, String>> history;
    /** 上一轮 RouteDecision.intent */
    private String lastIntent;
}
