package com.sky.ai.workflow;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.service.MultiAgentService;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * custom 引擎：直接包装现有 MultiAgentService，保证 Phase 1 行为与原实现一致。
 */
@RequiredArgsConstructor
public class CustomMultiAgentOrchestrator implements MultiAgentOrchestrator {

    private final MultiAgentService multiAgentService;

    @Override
    @SuppressWarnings("unchecked")
    public WorkflowResult orchestrate(WorkflowState state) {
        if (state == null) {
            throw new IllegalArgumentException("workflow state 不能为空");
        }
        List<String> domains = state.getMetadata() != null && state.getMetadata().get("domains") instanceof List
                ? (List<String>) state.getMetadata().get("domains") : Collections.emptyList();
        Map<String, Object> out = multiAgentService.collab(
                state.getUserId(), state.getStoreId(), state.getMessage(), domains);
        if (out == null) {
            return WorkflowResult.builder()
                    .agents(Collections.emptyList())
                    .needHuman(Boolean.TRUE.equals(state.getNeedHuman()))
                    .traceId(state.getTraceId())
                    .build();
        }
        List<Map<String, Object>> agents = out.get("agents") instanceof List
                ? new ArrayList<>((List<Map<String, Object>>) out.get("agents"))
                : new ArrayList<>();
        return WorkflowResult.builder()
                .id(longValue(out.get("id")))
                .plan(stringValue(out.get("plan")))
                .agents(agents)
                .result(stringValue(out.get("result")))
                .status(stringValue(out.get("status")))
                .degraded(Boolean.TRUE.equals(out.get("degraded")))
                .successCount(intValue(out.get("successCount")))
                .failedCount(intValue(out.get("failedCount")))
                .attempts(intValue(out.get("attempts")))
                .needHuman(Boolean.TRUE.equals(state.getNeedHuman()))
                .traceId(state.getTraceId())
                .build();
    }

    @Override
    public List<AgentCollabRun> listRuns(Long userId) {
        return multiAgentService.list(userId);
    }

    private Long longValue(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : null;
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private int intValue(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }
}
