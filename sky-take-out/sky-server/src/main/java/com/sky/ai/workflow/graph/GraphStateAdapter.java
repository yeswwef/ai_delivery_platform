package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.sky.ai.workflow.WorkflowState;
import com.sky.ai.workflow.entity.AgentWorkflowRun;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 SAA Graph 的 OverAllState 与节点输出合并成可持久化的 WorkflowState 快照。
 */
final class GraphStateAdapter {

    private GraphStateAdapter() {
    }

    static WorkflowState toWorkflowState(OverAllState state, Map<String, Object> out, Long workflowRunId) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (state != null) {
            try {
                Map<String, Object> all = state.data();
                if (all != null) {
                    data.putAll(all);
                }
            } catch (Exception ignored) {
                // 状态读取失败时仍用节点输出与基础字段构造快照
            }
        }
        if (out != null) {
            data.putAll(out);
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("iterations", asInt(data.get("iterations"), 0));
        metadata.put("workflowEngine", "graph");
        putIfPresent(metadata, "validationPassed", data.get("validationPassed"));
        putIfPresent(metadata, "done", data.get("done"));
        putIfPresent(metadata, "domains", data.get("domains"));
        putIfPresent(metadata, "requiredRoles", data.get("requiredRoles"));
        putIfPresent(metadata, "roles", data.get("roles"));
        putIfPresent(metadata, "workflowRunId", data.get("workflowRunId"));
        putIfPresent(metadata, "collabRunId", data.get("runId"));

        return WorkflowState.builder()
                .userId(asLong(data.get("userId")))
                .storeId(asLong(data.get("storeId")))
                .message(asString(data.get("message")))
                .conversationId(asString(data.get("conversationId")))
                .runId(workflowRunId == null ? null : String.valueOf(workflowRunId))
                .traceId(asString(data.get("traceId")))
                .plan(asString(data.get("plan")))
                .agents(asAgents(data.get("agents")))
                .result(asString(data.get("answer")))
                .status(asStringOrDefault(data.get("status"), "RUNNING"))
                .degraded(asBooleanOrNull(data.get("degraded")))
                .successCount(asInteger(data.get("successCount")))
                .failedCount(asInteger(data.get("failedCount")))
                .attempts(asInteger(data.get("attempts")))
                .needHuman(asBoolean(data.get("needHuman")))
                .humanTaskId(asLong(data.get("humanTaskId")))
                .error(asString(data.get("error")))
                .metadata(metadata)
                .build();
    }

    /**
     * 把持久化的 WorkflowState 还原成图节点可读的状态 Map（用于 resume 续跑）。
     */
    static Map<String, Object> toGraphState(WorkflowState state, AgentWorkflowRun run) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (state != null) {
            putIfPresent(data, "userId", state.getUserId());
            putIfPresent(data, "storeId", state.getStoreId());
            putIfPresent(data, "message", state.getMessage());
            putIfPresent(data, "conversationId", state.getConversationId());
            putIfPresent(data, "traceId", state.getTraceId());
            putIfPresent(data, "plan", state.getPlan());
            putIfPresent(data, "agents", state.getAgents());
            putIfPresent(data, "answer", state.getResult());
            putIfPresent(data, "status", state.getStatus());
            putIfPresent(data, "degraded", state.getDegraded());
            putIfPresent(data, "successCount", state.getSuccessCount());
            putIfPresent(data, "failedCount", state.getFailedCount());
            putIfPresent(data, "attempts", state.getAttempts());
            putIfPresent(data, "needHuman", state.getNeedHuman());
            putIfPresent(data, "humanTaskId", state.getHumanTaskId());
            putIfPresent(data, "error", state.getError());
        }
        if (run != null) {
            putIfPresent(data, "userId", data.getOrDefault("userId", run.getUserId()));
            putIfPresent(data, "storeId", data.getOrDefault("storeId", run.getStoreId()));
            putIfPresent(data, "message", data.getOrDefault("message", run.getMessage()));
            putIfPresent(data, "conversationId", data.getOrDefault("conversationId", run.getConversationId()));
            putIfPresent(data, "traceId", data.getOrDefault("traceId", run.getTraceId()));
            putIfPresent(data, "workflowRunId", run.getId());
            putIfPresent(data, "runId", data.getOrDefault("runId", run.getAgentCollabRunId()));
        }
        Map<String, Object> metadata = state == null ? null : state.getMetadata();
        if (metadata != null) {
            putIfPresent(data, "domains", metadata.get("domains"));
            putIfPresent(data, "requiredRoles", metadata.get("requiredRoles"));
            putIfPresent(data, "roles", metadata.get("roles"));
            putIfPresent(data, "iterations", metadata.get("iterations"));
            putIfPresent(data, "validationPassed", metadata.get("validationPassed"));
            putIfPresent(data, "done", metadata.get("done"));
            putIfPresent(data, "validationScore", metadata.get("validationScore"));
            Long workflowRunId = asLong(metadata.get("workflowRunId"));
            if (workflowRunId != null) {
                data.put("workflowRunId", workflowRunId);
            }
            Long collabRunId = asLong(metadata.get("collabRunId"));
            if (collabRunId != null) {
                data.put("runId", collabRunId);
            }
        }
        if (state != null) {
            Long stateRunId = asLong(state.getRunId());
            if (stateRunId != null && !data.containsKey("workflowRunId")) {
                data.put("workflowRunId", stateRunId);
            }
        }
        if (data.get("workflowRunId") == null && run != null && run.getId() != null) {
            data.put("workflowRunId", run.getId());
        }
        if (data.get("iterations") == null) {
            data.put("iterations", 0);
        }
        return data;
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String asStringOrDefault(Object value, String defaultValue) {
        String text = asString(value);
        return text == null || text.trim().isEmpty() ? defaultValue : text;
    }

    private static Long asLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Integer asInteger(Object value) {
        Long number = asLong(value);
        return number == null ? null : number.intValue();
    }

    private static int asInt(Object value, int defaultValue) {
        Integer number = asInteger(value);
        return number == null ? defaultValue : number;
    }

    private static Boolean asBooleanOrNull(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static boolean asBoolean(Object value) {
        return Boolean.TRUE.equals(asBooleanOrNull(value));
    }

    private static List<Map<String, Object>> asAgents(Object value) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        copy.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                    out.add(copy);
                }
            }
        }
        return out;
    }
}
