package com.sky.ai.router;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class RouterExecutor {

    private final List<RouteHandler> handlers;
    private final AiRouterProperties properties;
    private final AnswerVerifier answerVerifier;

    public ChatResult execute(ChatContext context, RouteDecision decision) {
        return execute(context, decision, false);
    }

    public ChatResult executeForced(ChatContext context, RouteDecision decision) {
        return execute(context, decision, true);
    }

    private ChatResult execute(ChatContext context, RouteDecision decision, boolean force) {
        if (decision == null || decision.getRoute() == null) {
            return null;
        }
        String route = decision.getRoute().toLowerCase();
        if (!force && (!properties.isEnabled() || !properties.routeEnabled(route))) {
            return null;
        }
        for (RouteHandler handler : handlers) {
            if (handler.route().equalsIgnoreCase(decision.getRoute())) {
                try {
                    ChatResult result = handler.handle(context, decision);
                    if (result != null) {
                        if (result.getMeta() == null) {
                            Map<String, Object> meta = new LinkedHashMap<>();
                            meta.put("routerConfidence", decision.getConfidence());
                            meta.put("routerReason", decision.getReason());
                            result.setMeta(meta);
                        }
                        return answerVerifier.verify(context, decision, result);
                    }
                } catch (Exception e) {
                    log.warn("route {} handler failed: {}", route, e.getMessage());
                }
            }
        }
        return null;
    }
}
