package com.sky.ai.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 多 Agent 编排结果。
 *
 * <p>toMap() 仅返回历史 MultiAgentService.collab 的 9 个字段，保证
 * /user/agent/collab 与 AiServiceImpl 的现有消费方在 Phase 1 不需要改动。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowResult {

    private Long id;
    private String plan;
    private List<Map<String, Object>> agents;
    private String result;
    private String status;
    private boolean degraded;
    private int successCount;
    private int failedCount;
    private int attempts;

    /** 以下字段为后续图引擎/可观测预留，Phase 1 不写入 Map 输出。 */
    private String traceId;
    private String runId;
    private boolean needHuman;
    private Long humanTaskId;

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("plan", plan);
        out.put("agents", agents == null ? Collections.emptyList() : agents);
        out.put("result", result);
        out.put("status", status);
        out.put("degraded", degraded);
        out.put("successCount", successCount);
        out.put("failedCount", failedCount);
        out.put("attempts", attempts);
        return out;
    }
}
