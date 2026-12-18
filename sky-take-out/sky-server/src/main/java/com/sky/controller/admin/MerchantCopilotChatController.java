package com.sky.controller.admin;

import com.sky.context.BaseContext;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.MerchantCopilotChatService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 商家 AI 参谋对话（多轮）：只读经营分析，不写业务表。
 */
@Slf4j
@RestController
@RequestMapping("/admin/copilot")
@RequirePermission("copilot:read")
public class MerchantCopilotChatController {

    @Autowired
    private MerchantCopilotChatService chatService;

    @PostMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestBody Map<String, Object> body) {
        try {
            Long employeeId = BaseContext.getCurrentId();
            Long conversationId = toLong(body == null ? null : body.get("conversationId"));
            String message = body == null || body.get("message") == null ? null : String.valueOf(body.get("message"));
            Integer days = toInteger(body == null ? null : body.get("days"));
            return Result.success(chatService.chat(employeeId, conversationId, message, days));
        } catch (Exception e) {
            log.warn("商家 Copilot 对话失败: {}", e.getMessage());
            return Result.error(e.getMessage() == null ? "对话失败" : e.getMessage());
        }
    }

    @GetMapping("/conversations")
    public Result<List<Map<String, Object>>> conversations() {
        try {
            return Result.success(chatService.conversations(BaseContext.getCurrentId()));
        } catch (Exception e) {
            return Result.error(e.getMessage() == null ? "查询会话失败" : e.getMessage());
        }
    }

    @GetMapping("/conversations/{id}/messages")
    public Result<List<Map<String, Object>>> messages(@PathVariable Long id) {
        try {
            return Result.success(chatService.messages(BaseContext.getCurrentId(), id));
        } catch (Exception e) {
            return Result.error(e.getMessage() == null ? "查询消息失败" : e.getMessage());
        }
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty() || "null".equals(s)) {
            return null;
        }
        return Long.valueOf(s);
    }

    private Integer toInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty() || "null".equals(s)) {
            return null;
        }
        return Integer.valueOf(s);
    }
}
