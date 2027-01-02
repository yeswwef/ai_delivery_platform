package com.sky.ai.router;

import com.sky.ai.workflow.MultiAgentOrchestrator;
import com.sky.ai.workflow.WorkflowResult;
import com.sky.ai.workflow.WorkflowState;
import com.sky.service.StoreQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class WorkflowHandler implements RouteHandler {

    private final MultiAgentOrchestrator multiAgentOrchestrator;
    private final StoreQueryService storeQueryService;

    @Override
    public String route() {
        return "WORKFLOW";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        WorkflowResult result = null;
        try {
            List<String> domains = decision.getDomains() == null
                    ? new ArrayList<>() : decision.getDomains();
            List<String> requiredRoles = DomainExtractor.requiredRoles(domains);
            java.util.Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("domains", domains);
            metadata.put("requiredRoles", requiredRoles);
            result = multiAgentOrchestrator.orchestrate(WorkflowState.builder()
                    .userId(context.getUserId() == null ? 5L : context.getUserId())
                    .storeId(context.getStoreId())
                    .message(context.getMessage())
                    .conversationId(context.getConversationId() == null
                            ? null : String.valueOf(context.getConversationId()))
                    .metadata(metadata)
                    .build());
        } catch (Exception e) {
            result = null;
        }
        String answer = result == null ? null : result.getResult();
        List<Map<String, Object>> traces = new ArrayList<>();
        if (result != null && result.getAgents() != null) {
            for (Map<String, Object> item : result.getAgents()) {
                if (item != null) {
                    traces.add(item);
                }
            }
        }
        boolean failed = answer == null || answer.trim().isEmpty()
                || "null".equals(answer) || answer.contains("\u4e13\u5bb6\u672a\u8fd4\u56de");
        if (failed) {
            String fact = storeQueryService.currentStoreFactAnswer(
                    context.getStoreId(), context.getMessage());
            if (fact != null) {
                answer = fact;
                failed = false;
            }
        }
        return ChatResult.builder()
                .answer(failed ? "\u590d\u6742\u4efb\u52a1\u6682\u65f6\u4e0d\u53ef\u7528\uff0c\u5df2\u4e3a\u4f60\u8f6c\u4eba\u5de5\u5904\u7406\uff1b\u4e5f\u53ef\u4ee5\u76f4\u63a5\u544a\u8bc9\u6211\u83dc\u540d\u3001\u4eba\u6570\u548c\u9884\u7b97\u3002" : answer)
                .sources(Collections.emptyList())
                .traces(traces)
                .handler("WorkflowHandler")
                .route("WORKFLOW")
                .build();
    }
}
