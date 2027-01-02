package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.sky.agent.service.MultiAgentService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 专家并行执行节点：一次图节点里并发调度 Planner 选出的多个专家，
 * 复用 MultiAgentService 现有的角色 Prompt、重试、共享超时和降级逻辑。
 */
public class ExpertNode {

    private final MultiAgentService multiAgentService;

    public ExpertNode(MultiAgentService multiAgentService) {
        this.multiAgentService = multiAgentService;
    }

    public Map<String, Object> apply(OverAllState state) {
        Long userId = NodeValues.longValue(state, "userId", 5L);
        Long storeId = NodeValues.longOrNull(state, "storeId");
        long runId = NodeValues.longValue(state, "runId", 0L);
        String message = NodeValues.string(state, "message", "");
        String plan = NodeValues.string(state, "plan", "");
        List<String> roles = NodeValues.roles(state);
        List<Map<String, Object>> trace = multiAgentService.runParallelSpecialists(
                userId, storeId, runId, roles, message, plan);
        int successCount = 0;
        int failedCount = 0;
        for (Map<String, Object> item : trace) {
            if ("SUCCESS".equals(item.get("status"))) {
                successCount++;
            } else {
                failedCount++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("agents", trace);
        out.put("successCount", successCount);
        out.put("failedCount", failedCount);
        out.put("attempts", multiAgentService.getSpecialistMaxAttempts());
        return out;
    }
}
