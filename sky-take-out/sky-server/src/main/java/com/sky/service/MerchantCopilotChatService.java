package com.sky.service;

import java.util.List;
import java.util.Map;

/**
 * 商家 AI 参谋对话（多轮）。
 */
public interface MerchantCopilotChatService {

    Map<String, Object> chat(Long employeeId, Long conversationId, String message, Integer days);

    List<Map<String, Object>> conversations(Long employeeId);

    List<Map<String, Object>> messages(Long employeeId, Long conversationId);
}
