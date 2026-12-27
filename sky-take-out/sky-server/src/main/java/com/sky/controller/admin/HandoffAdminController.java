package com.sky.controller.admin;

import com.sky.context.BaseContext;
import com.sky.entity.AiMessage;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.AuditLogService;
import com.sky.service.HandoffService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/handoff")
@RequiredArgsConstructor
@RequirePermission("handoff:agent")
public class HandoffAdminController {

    private final HandoffService handoffService;
    private final AuditLogService auditLogService;

    @GetMapping("/agent/me")
    public Result<Map<String, Object>> me() {
        return Result.success(handoffService.agentInfo(BaseContext.getCurrentId()));
    }

    @PostMapping("/agent/online")
    public Result<Map<String, Object>> online() {
        try {
            Long employeeId = BaseContext.getCurrentId();
            Map<String, Object> info = handoffService.agentOnline(employeeId);
            auditLogService.log("HANDOFF_AGENT_ONLINE", "employee", String.valueOf(employeeId), "SUCCESS");
            return Result.success(info);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/agent/offline")
    public Result<Map<String, Object>> offline() {
        try {
            Long employeeId = BaseContext.getCurrentId();
            Map<String, Object> info = handoffService.agentOffline(employeeId);
            auditLogService.log("HANDOFF_AGENT_OFFLINE", "employee", String.valueOf(employeeId), "SUCCESS");
            return Result.success(info);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/agent/heartbeat")
    public Result<Map<String, Object>> heartbeat() {
        try {
            return Result.success(handoffService.agentHeartbeat(BaseContext.getCurrentId()));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/tickets")
    public Result<List<Map<String, Object>>> tickets(@RequestParam(defaultValue = "mine") String box) {
        try {
            return Result.success(handoffService.agentTickets(BaseContext.getCurrentId(), box));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/tickets/{id}")
    public Result<Map<String, Object>> ticketDetail(@PathVariable Long id) {
        try {
            return Result.success(handoffService.ticketDetail(BaseContext.getCurrentId(), id));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/tickets/{id}/accept")
    public Result<Map<String, Object>> accept(@PathVariable Long id) {
        try {
            Long employeeId = BaseContext.getCurrentId();
            Map<String, Object> ticket = handoffService.acceptTicket(employeeId, id);
            auditLogService.log("HANDOFF_TICKET_ACCEPT", "ticket", String.valueOf(id), "SUCCESS");
            return Result.success(ticket);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/tickets/{id}/messages")
    public Result<AiMessage> sendMessage(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        try {
            Long employeeId = BaseContext.getCurrentId();
            String content = body == null || body.get("content") == null ? null : String.valueOf(body.get("content"));
            return Result.success(handoffService.agentSendMessage(employeeId, id, content));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/tickets/{id}/close")
    public Result<Map<String, Object>> close(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        try {
            Long employeeId = BaseContext.getCurrentId();
            String reason = body == null || body.get("reason") == null ? null : String.valueOf(body.get("reason"));
            Map<String, Object> ticket = handoffService.agentCloseTicket(employeeId, id, reason);
            auditLogService.log("HANDOFF_TICKET_CLOSE", "ticket", String.valueOf(id), "SUCCESS");
            return Result.success(ticket);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/tickets/{id}/transfer")
    public Result<Map<String, Object>> transfer(@PathVariable Long id) {
        try {
            Long employeeId = BaseContext.getCurrentId();
            Map<String, Object> ticket = handoffService.transferTicket(employeeId, id);
            auditLogService.log("HANDOFF_TICKET_TRANSFER", "ticket", String.valueOf(id), "SUCCESS");
            return Result.success(ticket);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/history")
    public Result<Map<String, Object>> history(@RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) String rating,
                                               @RequestParam(defaultValue = "1") Integer page,
                                               @RequestParam(defaultValue = "20") Integer size) {
        try {
            return Result.success(handoffService.handoffHistory(keyword, status, rating, page, size));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) Integer days) {
        try {
            return Result.success(handoffService.handoffStats(days));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/scopes")
    public Result<Map<String, Object>> scopes() {
        return Result.success(handoffService.scopeOptions());
    }

    @PutMapping("/scopes/{employeeId}")
    public Result<Map<String, Object>> saveScopes(@PathVariable Long employeeId,
                                                  @RequestBody(required = false) Map<String, Object> body) {
        try {
            List<Long> merchantIds = parseIds(body == null ? null : body.get("merchantIds"));
            List<Long> storeIds = parseIds(body == null ? null : body.get("storeIds"));
            Map<String, Object> result = handoffService.saveAgentScopes(employeeId, merchantIds, storeIds);
            auditLogService.log("HANDOFF_SCOPE_UPDATE", "employee", String.valueOf(employeeId), "SUCCESS");
            return Result.success(result);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        }
    }

    private List<Long> parseIds(Object value) {
        List<Long> ids = new java.util.ArrayList<>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item instanceof Number) {
                    ids.add(((Number) item).longValue());
                } else if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    try {
                        ids.add(Long.parseLong(String.valueOf(item).trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return ids;
    }
}
