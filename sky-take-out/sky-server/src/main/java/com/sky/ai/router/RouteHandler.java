package com.sky.ai.router;

public interface RouteHandler {
    String route();

    ChatResult handle(ChatContext context, RouteDecision decision);
}
