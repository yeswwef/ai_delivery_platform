package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PlanNode {

    private final MultiAgentService multiAgentService;
    private final LlmClient llmClient;

    public PlanNode(MultiAgentService multiAgentService, LlmClient llmClient) {
        this.multiAgentService = multiAgentService;
        this.llmClient = llmClient;
    }

    public Map<String, Object> apply(OverAllState state) {
        String message = NodeValues.string(state, "message", "");
        String planResult = llmClient.chat(multiAgentService.plannerPrompt(), message);
        String planText = planResult == null ? "" : planResult;
        List<String> requiredRoles = NodeValues.list(state, "requiredRoles");
        List<String> domains = NodeValues.list(state, "domains");
        List<String> roles = multiAgentService.parseRoles(planText, message, requiredRoles);
        int iterations = NodeValues.intValue(state, "iterations", 0) + 1;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plan", planText);
        out.put("roles", roles);
        out.put("iterations", iterations);
        return out;
    }
}
