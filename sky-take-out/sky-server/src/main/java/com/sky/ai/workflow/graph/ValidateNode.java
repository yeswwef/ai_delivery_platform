package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.sky.ai.router.AnswerVerifier;
import com.sky.ai.router.ChatContext;
import com.sky.ai.router.ChatResult;
import com.sky.ai.router.RouteDecision;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 校验节点：复用 AnswerVerifier 的硬校验（RAG 依据、商品归属、越权写操作声明）
 * 和 AnswerSanitizer 的 Markdown 清洗；不通过时标记 needHuman 并走人工门节点。
 */
public class ValidateNode {

    private final AnswerVerifier answerVerifier;

    public ValidateNode(AnswerVerifier answerVerifier) {
        this.answerVerifier = answerVerifier;
    }

    public Map<String, Object> apply(OverAllState state) {
        String answer = NodeValues.string(state, "answer", "");
        Long userId = NodeValues.longValue(state, "userId", 5L);
        Long storeId = NodeValues.longOrNull(state, "storeId");
        String message = NodeValues.string(state, "message", "");
        ChatContext context = ChatContext.builder()
                .userId(userId).storeId(storeId).message(message).build();
        RouteDecision decision = RouteDecision.builder()
                .route("WORKFLOW").intent("complex").confidence(1.0).reason("graph").build();
        ChatResult result = ChatResult.builder()
                .answer(answer)
                .sources(Collections.emptyList())
                .products(Collections.emptyList())
                .handler("WorkflowHandler")
                .route("WORKFLOW")
                .build();
        ChatResult checked = answerVerifier.verify(context, decision, result);
        String finalAnswer = checked == null ? answer : checked.getAnswer();
        boolean verified = checked != null && checked.getMeta() != null
                && Boolean.TRUE.equals(checked.getMeta().get("verified"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answer", finalAnswer == null ? "" : finalAnswer);
        out.put("validationPassed", verified);
        // 是否转人工由条件边按“验证是否通过 + 是否还有重试次数”决定
        out.put("needHuman", false);
        return out;
    }
}
