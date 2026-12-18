package com.sky.ai.router;

import org.springframework.stereotype.Component;

import java.util.Collections;

@Component
public class HandoffHandler implements RouteHandler {

    @Override
    public String route() {
        return "HANDOFF";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        return ChatResult.builder()
                .answer("\u8fd9\u7c7b\u95ee\u9898\u9700\u8981\u4eba\u5de5\u6838\u5b9e\uff0c\u6211\u5df2\u7ecf\u4e3a\u4f60\u767b\u8bb0\u8f6c\u4eba\u5de5\uff0c\u8bf7\u7a0d\u5019\u3002")
                .sources(Collections.emptyList())
                .handler("handoffToHuman")
                .route("HANDOFF")
                .build();
    }
}
