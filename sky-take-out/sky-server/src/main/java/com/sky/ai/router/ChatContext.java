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
    /** 当前会话的业务域，不等于 Route */
    private String domain;
    /** 当前 Route */
    private String route;
    /** 当前 intent */
    private String intent;
    /** 会话槽位快照 */
    private Map<String, Object> slots;
    /** 待确认动作，如 CONFIRM_COMBO / CONFIRM_CART */
    private String pendingAction;
    /** 状态更新时间 */
    private String updatedAt;
}
