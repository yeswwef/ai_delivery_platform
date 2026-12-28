package com.sky.controller.admin;

import com.sky.ai.router.AgentRouter;
import com.sky.ai.router.ChatContext;
import com.sky.ai.router.ChatResult;
import com.sky.ai.router.RouteDecision;
import com.sky.ai.router.RouterExecutor;
import com.sky.ai.router.WorkflowHandler;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Router debug endpoint. It only classifies or executes a handler, never writes business data.
 */
@RestController
@RequestMapping("/admin/router")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "sky.ai.router-debug-enabled", havingValue = "true")
@RequirePermission("platform:cross-store")
public class RouterDebugController {

    private final AgentRouter agentRouter;
    private final RouterExecutor routerExecutor;
    private final WorkflowHandler workflowHandler;

    @GetMapping("/classify")
    public Result<RouteDecision> classify(@RequestParam String message) {
        return Result.success(agentRouter.decide(message, "UNKNOWN"));
    }

    @GetMapping("/execute")
    public Result<ChatResult> execute(@RequestParam String message,
                                      @RequestParam(required = false) Long userId,
                                      @RequestParam(required = false) Long storeId,
                                      @RequestParam(required = false) Long conversationId) {
        RouteDecision decision = agentRouter.decide(message, "UNKNOWN");
        ChatContext context = ChatContext.builder()
                .userId(userId == null ? 5L : userId)
                .storeId(storeId)
                .conversationId(conversationId == null ? 0L : conversationId)
                .message(message)
                .build();
        ChatResult result = routerExecutor.executeForced(context, decision);
        if (result == null && decision != null && "WORKFLOW".equalsIgnoreCase(decision.getRoute())) {
            result = workflowHandler.handle(context, decision);
        }
        if (result == null) {
            return Result.error("no handler for route " + (decision == null ? "null" : decision.getRoute()));
        }
        return Result.success(result);
    }
}
