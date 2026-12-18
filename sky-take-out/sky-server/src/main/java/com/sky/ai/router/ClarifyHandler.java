package com.sky.ai.router;

import org.springframework.stereotype.Component;

import java.util.Collections;

@Component
public class ClarifyHandler implements RouteHandler {

    @Override
    public String route() {
        return "CLARIFY";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        String m = context.getMessage() == null ? "" : context.getMessage();
        String answer;
        if (m.contains("取消")) {
            answer = "你想取消哪一笔订单？请回复订单号，或说“最近一笔”，我先帮你确认订单状态。";
        } else if (m.contains("退款")) {
            answer = "你想退哪一笔订单？请回复订单号，我帮你核对支付状态和可退金额。";
        } else if (m.contains("地址")) {
            answer = "你要改哪一笔订单的地址？请回复订单号，并告诉我新的收货地址。";
        } else if (m.contains("推荐") || m.contains("配餐")) {
            answer = "请告诉我人数、预算和是否吃辣，我再帮你配一桌。";
        } else if (m.contains("多久") || m.contains("送到")) {
            answer = "请告诉我收货地址或门店，我帮你确认配送范围和预计时间。";
        } else if (m.contains("订单")) {
            answer = "你想看哪一笔订单？请回复订单号，或说“最近一笔”，我再帮你查。";
        } else {
            answer = "请补充订单号、门店、人数或预算等信息，我再帮你处理。";
        }
        return ChatResult.builder()
                .answer(answer)
                .sources(Collections.emptyList())
                .handler("clarify")
                .route("CLARIFY")
                .build();
    }
}
