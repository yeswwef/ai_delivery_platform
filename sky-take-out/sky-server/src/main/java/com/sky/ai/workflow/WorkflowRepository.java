package com.sky.ai.workflow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.workflow.entity.AgentWorkflowCheckpoint;
import com.sky.ai.workflow.entity.AgentWorkflowNodeRun;
import com.sky.ai.workflow.entity.AgentWorkflowRun;
import com.sky.ai.workflow.mapper.AgentWorkflowCheckpointMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowHumanTaskMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowNodeRunMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowRunMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 多 Agent 工作流的状态持久化与 checkpoint 服务。
 *
 * <p>负责：建 run、序列化/恢复 WorkflowState、写节点 checkpoint、更新 run 进度、
 * 记录 node_run、结束 run、CAS 更新 run 状态。后续 Phase 4 的 Resume 与 Phase 5 的
 * HITL 均以本类为写入口。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowRepository {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCEEDED = "SUCCEEDED";
    public static final String STATUS_DEGRADED = "DEGRADED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_PAUSED_HUMAN = "PAUSED_HUMAN";
    public static final String STATUS_CANCELLED = "CANCELLED";

    private static final String NODE_RUNNING = "RUNNING";
    private static final String NODE_SUCCESS = "SUCCESS";

    private final AgentWorkflowRunMapper runMapper;
    private final AgentWorkflowCheckpointMapper checkpointMapper;
    private final AgentWorkflowNodeRunMapper nodeRunMapper;
    /**
     * 预留给 Phase 5 人工任务；当前 Step 2 不直接使用，但避免后续再改构造注入。
     */
    private final AgentWorkflowHumanTaskMapper humanTaskMapper;
    private final ObjectMapper objectMapper;

    /**
     * 新建工作流运行记录，并把初始状态写入 state_json。
     */
    public AgentWorkflowRun createRun(WorkflowState state) {
        if (state == null || !StringUtils.hasText(state.getMessage())) {
            throw new IllegalArgumentException("用户问题不能为空");
        }
        if (state.getUserId() == null) {
            throw new IllegalArgumentException("用户ID不能为空");
        }
        String traceId = StringUtils.hasText(state.getTraceId())
                ? state.getTraceId()
                : "wf-" + UUID.randomUUID().toString().replace("-", "");
        AgentWorkflowRun run = AgentWorkflowRun.builder()
                .userId(state.getUserId())
                .storeId(state.getStoreId())
                .conversationId(state.getConversationId())
                .message(state.getMessage())
                .status(STATUS_RUNNING)
                .iterations(0)
                .traceId(traceId)
                .version(0)
                .build();
        runMapper.insert(run);
        state.setRunId(run.getId() == null ? null : String.valueOf(run.getId()));
        state.setTraceId(traceId);
        state.setStatus(STATUS_RUNNING);
        state.setError(null);
        String initialStateJson = serializeState(state);
        run.setStateJson(initialStateJson);
        runMapper.updateProgress(run);
        run.setVersion(1);
        log.info("workflow run created id={} userId={} storeId={} traceId={}",
                run.getId(), run.getUserId(), run.getStoreId(), run.getTraceId());
        return run;
    }

    /**
     * 记录兼容旧 agent_collab_run 的主键关联（Phase 4 Step 3）。
     */
    public boolean linkCollabRun(Long runId, Long agentCollabRunId) {
        if (runId == null || agentCollabRunId == null) {
            return false;
        }
        return runMapper.updateProgress(AgentWorkflowRun.builder()
                .id(runId)
                .agentCollabRunId(agentCollabRunId)
                .build()) > 0;
    }

    public AgentWorkflowRun getRun(Long runId) {
        if (runId == null) {
            return null;
        }
        return runMapper.getById(runId);
    }

    public AgentWorkflowRun getRunForUser(Long runId, Long userId) {
        if (runId == null || userId == null) {
            return null;
        }
        return runMapper.getByIdAndUser(runId, userId);
    }

    /**
     * 把节点完成后的状态写成 checkpoint，并更新 run 的当前节点/进度快照。
     *
     * @return 新写入的 checkpoint（含自增 id 与版本号）
     */
    public AgentWorkflowCheckpoint saveCheckpoint(Long runId, String nodeName, WorkflowState state) {
        if (runId == null) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (!StringUtils.hasText(nodeName)) {
            throw new IllegalArgumentException("nodeName 不能为空");
        }
        if (state == null) {
            throw new IllegalArgumentException("workflow state 不能为空");
        }
        AgentWorkflowRun run = runMapper.getById(runId);
        if (run == null) {
            throw new IllegalArgumentException("工作流运行不存在: " + runId);
        }
        String stateJson = serializeState(state);
        AgentWorkflowCheckpoint latest = checkpointMapper.latestByRun(runId);
        int nextVersion = latest == null || latest.getVersion() == null ? 1 : latest.getVersion() + 1;
        AgentWorkflowCheckpoint checkpoint = AgentWorkflowCheckpoint.builder()
                .runId(runId)
                .nodeName(nodeName)
                .stateJson(stateJson)
                .version(nextVersion)
                .build();
        checkpointMapper.insert(checkpoint);

        AgentWorkflowRun progress = AgentWorkflowRun.builder()
                .id(runId)
                .currentNode(nodeName)
                .iterations(iterationsOf(state))
                .planJson(state.getPlan())
                .stateJson(stateJson)
                .traceId(state.getTraceId())
                .agentCollabRunId(run.getAgentCollabRunId())
                .build();
        runMapper.updateProgress(progress);
        return checkpoint;
    }

    public AgentWorkflowCheckpoint latestCheckpoint(Long runId) {
        return runId == null ? null : checkpointMapper.latestByRun(runId);
    }

    public List<AgentWorkflowCheckpoint> listCheckpoints(Long runId) {
        return checkpointMapper.listByRun(runId);
    }

    /**
     * 读取最近 checkpoint 的 state_json；没有 checkpoint 时回退到 run 的初始/最新 state_json；
     * 两者都没有时按 run 基础字段构造最小状态。
     */
    public WorkflowState loadState(Long runId) {
        if (runId == null) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        AgentWorkflowRun run = runMapper.getById(runId);
        if (run == null) {
            throw new IllegalArgumentException("工作流运行不存在: " + runId);
        }
        AgentWorkflowCheckpoint checkpoint = checkpointMapper.latestByRun(runId);
        String stateJson = checkpoint != null ? checkpoint.getStateJson() : run.getStateJson();
        if (StringUtils.hasText(stateJson)) {
            return deserializeState(stateJson);
        }
        WorkflowState state = new WorkflowState();
        state.setUserId(run.getUserId());
        state.setStoreId(run.getStoreId());
        state.setMessage(run.getMessage());
        state.setConversationId(run.getConversationId());
        state.setRunId(String.valueOf(run.getId()));
        state.setTraceId(run.getTraceId());
        state.setPlan(run.getPlanJson());
        state.setResult(run.getResult());
        state.setStatus(run.getStatus());
        state.setError(run.getError());
        return state;
    }

    public Long startNodeRun(Long runId, String nodeName, int attempt) {
        if (runId == null || !StringUtils.hasText(nodeName)) {
            throw new IllegalArgumentException("runId/nodeName 不能为空");
        }
        AgentWorkflowNodeRun nodeRun = AgentWorkflowNodeRun.builder()
                .runId(runId)
                .nodeName(nodeName)
                .attempt(Math.max(1, attempt))
                .status(NODE_RUNNING)
                .build();
        nodeRunMapper.insert(nodeRun);
        return nodeRun.getId();
    }

    public void finishNodeRun(Long nodeRunId, String status, long durationMs, String error) {
        if (nodeRunId == null) {
            return;
        }
        int safeDuration = (int) Math.max(0L, Math.min(durationMs, Integer.MAX_VALUE));
        nodeRunMapper.finish(nodeRunId, StringUtils.hasText(status) ? status : NODE_SUCCESS, safeDuration, error);
    }

    public List<AgentWorkflowNodeRun> listNodeRuns(Long runId) {
        return nodeRunMapper.listByRun(runId);
    }

    /**
     * 结束工作流：把最终状态序列化到 state_json，并落库 result/status/error。
     */
    public boolean finishRun(Long runId, String status, WorkflowState state, String error) {
        if (runId == null) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        String finalStatus = StringUtils.hasText(status) ? status : STATUS_SUCCEEDED;
        String stateJson = null;
        String result = null;
        if (state != null) {
            state.setStatus(finalStatus);
            if (error != null) {
                state.setError(error);
            }
            stateJson = serializeState(state);
            result = state.getResult();
        }
        int changed = runMapper.finish(runId, finalStatus, result, stateJson, error);
        return changed > 0;
    }

    /**
     * CAS 状态迁移：仅当当前状态等于 expectStatus 时修改为 newStatus。
     */
    public boolean casStatus(Long runId, String expectStatus, String newStatus, String error) {
        if (runId == null || !StringUtils.hasText(expectStatus) || !StringUtils.hasText(newStatus)) {
            throw new IllegalArgumentException("runId/expectStatus/newStatus 不能为空");
        }
        return runMapper.casStatus(runId, expectStatus, newStatus, error) > 0;
    }

    /**
     * 恢复专用 CAS：同时校验归属用户、期望状态与可选版本号，只有一个请求能抢占
     * 执行权；重复请求不会再次执行同一 run。
     */
    public boolean casResume(Long runId, Long userId, String expectStatus,
                             Integer expectVersion, String newStatus, String error) {
        if (runId == null || userId == null
                || !StringUtils.hasText(expectStatus) || !StringUtils.hasText(newStatus)) {
            throw new IllegalArgumentException("runId/userId/expectStatus/newStatus 不能为空");
        }
        if (expectVersion != null && expectVersion < 0) {
            throw new IllegalArgumentException("expectVersion 不能为负数");
        }
        return runMapper.casResume(runId, userId, expectStatus, expectVersion, newStatus, error) > 0;
    }

    /**
     * 查询在 before 之前最后更新、当前仍为 RUNNING 的僵尸运行。
     * 仅给恢复扫描使用；limit 做上限保护（1..500）。
     */
    public List<AgentWorkflowRun> listStaleRunningRuns(LocalDateTime before, int limit) {
        if (before == null) {
            throw new IllegalArgumentException("before 不能为空");
        }
        int safeLimit = limit <= 0 ? 100 : Math.min(limit, 500);
        return runMapper.listStaleRunning(before, safeLimit);
    }

    public String serializeState(WorkflowState state) {
        if (state == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(state);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("工作流状态序列化失败: " + e.getOriginalMessage(), e);
        }
    }

    public WorkflowState deserializeState(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, WorkflowState.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("工作流状态反序列化失败: " + e.getOriginalMessage(), e);
        }
    }

    private Integer iterationsOf(WorkflowState state) {
        if (state == null || state.getMetadata() == null) {
            return null;
        }
        Object value = state.getMetadata().get("iterations");
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
