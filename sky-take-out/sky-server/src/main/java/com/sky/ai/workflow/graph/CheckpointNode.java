package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.sky.ai.workflow.WorkflowRepository;
import com.sky.ai.workflow.WorkflowState;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.Map;

/**
 * Phase 4 Step 3：给图节点包一层执行记录与 checkpoint 保存。
 *
 * <p>节点成功后写 agent_workflow_checkpoint 与 agent_workflow_node_run；
 * 节点异常时仅把 node_run 标为 FAILED 并向上抛出，由编排器统一回退 custom。</p>
 */
@Slf4j
public class CheckpointNode implements NodeAction {

    private static final String PARAM_WORKFLOW_RUN_ID = "workflowRunId";

    private final String nodeName;
    private final WorkflowRepository workflowRepository;
    private final NodeAction delegate;

    public CheckpointNode(String nodeName, WorkflowRepository workflowRepository, NodeAction delegate) {
        this.nodeName = nodeName;
        this.workflowRepository = workflowRepository;
        this.delegate = delegate;
    }

    @Override
    public Map<String, Object> apply(OverAllState state) throws Exception {
        Long workflowRunId = NodeValues.longOrNull(state, PARAM_WORKFLOW_RUN_ID);
        if (workflowRepository == null || workflowRunId == null) {
            return delegate.apply(state);
        }
        int attempt = attemptOf(state);
        Long nodeRunId = workflowRepository.startNodeRun(workflowRunId, nodeName, attempt);
        long startedAt = System.currentTimeMillis();
        try {
            Map<String, Object> out = delegate.apply(state);
            if (out == null) {
                out = Collections.emptyMap();
            }
            WorkflowState snapshot = GraphStateAdapter.toWorkflowState(state, out, workflowRunId);
            workflowRepository.saveCheckpoint(workflowRunId, nodeName, snapshot);
            workflowRepository.finishNodeRun(nodeRunId, "SUCCESS", System.currentTimeMillis() - startedAt, null);
            return out;
        } catch (Exception e) {
            workflowRepository.finishNodeRun(nodeRunId, "FAILED",
                    System.currentTimeMillis() - startedAt, errorOf(e));
            log.warn("workflow graph node failed node={} runId={} error={}", nodeName, workflowRunId, e.getMessage());
            throw e;
        }
    }

    private int attemptOf(OverAllState state) {
        int iterations = Math.max(1, NodeValues.intValue(state, "iterations", 0));
        if ("plan".equals(nodeName)) {
            return iterations;
        }
        if ("expert".equals(nodeName) || "compose".equals(nodeName) || "validate".equals(nodeName)) {
            return Math.max(1, iterations);
        }
        return 1;
    }

    private String errorOf(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = e.getClass().getSimpleName();
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
