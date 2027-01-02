package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.CompileConfig;
import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.KeyStrategyFactoryBuilder;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.action.AsyncEdgeAction;
import com.alibaba.cloud.ai.graph.action.AsyncNodeAction;
import com.alibaba.cloud.ai.graph.action.AsyncNodeActionWithConfig;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;
import com.sky.ai.router.AnswerVerifier;
import com.sky.ai.workflow.CustomMultiAgentOrchestrator;
import com.sky.ai.workflow.MultiAgentOrchestrator;
import com.sky.ai.workflow.WorkflowProperties;
import com.sky.ai.workflow.WorkflowRepository;
import com.sky.ai.workflow.WorkflowResult;
import com.sky.ai.workflow.WorkflowState;
import com.sky.ai.workflow.entity.AgentWorkflowCheckpoint;
import com.sky.ai.workflow.entity.AgentWorkflowRun;
import com.sky.exception.BaseException;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Phase 3：基于 Spring AI Alibaba Graph 的状态图编排实现；Phase 4 Step 3 接入
 * agent_workflow_run / checkpoint / node_run 持久化。
 *
 * <p>图结构：loadState → plan →（有角色 ? expert 并行 : humanGate）→
 * compose → validate →（通过 : end；失败且还有次数 : plan 重试；否则 humanGate）→ end。
 * 每个节点外层包裹 CheckpointNode，节点成功后记录 node_run 并保存 state_json 快照。
 * 任何图异常都会回退到现有的 CustomMultiAgentOrchestrator，保证接口行为不退化。</p>
 */
@Slf4j
public class GraphMultiAgentOrchestrator implements MultiAgentOrchestrator {

    private final MultiAgentService multiAgentService;
    private final LlmClient llmClient;
    private final AnswerVerifier answerVerifier;
    private final WorkflowRepository workflowRepository;
    private final WorkflowProperties properties;
    private final CompiledGraph compiledGraph;

    public GraphMultiAgentOrchestrator(MultiAgentService multiAgentService,
                                       LlmClient llmClient,
                                       AnswerVerifier answerVerifier,
                                       WorkflowProperties properties) {
        this(multiAgentService, llmClient, answerVerifier, null, properties);
    }

    public GraphMultiAgentOrchestrator(MultiAgentService multiAgentService,
                                       LlmClient llmClient,
                                       AnswerVerifier answerVerifier,
                                       WorkflowRepository workflowRepository,
                                       WorkflowProperties properties) {
        this.multiAgentService = multiAgentService;
        this.llmClient = llmClient;
        this.answerVerifier = answerVerifier;
        this.workflowRepository = workflowRepository;
        this.properties = properties;
        this.compiledGraph = buildGraph();
    }

    private KeyStrategyFactory stateKeys() {
        KeyStrategyFactoryBuilder builder = new KeyStrategyFactoryBuilder();
        for (String key : new String[]{"userId", "storeId", "message", "conversationId", "runId",
                "workflowRunId", "traceId", "plan", "domains", "requiredRoles", "roles", "agents", "successCount", "failedCount",
                "attempts", "answer", "degraded", "status", "validationPassed", "needHuman", "done",
                "iterations"}) {
            builder.addStrategy(key, new ReplaceStrategy());
        }
        return builder.build();
    }

    private CompiledGraph buildGraph() {
        try {
            LoadStateNode loadStateNode = new LoadStateNode();
            PlanNode planNode = new PlanNode(multiAgentService, llmClient);
            ExpertNode expertNode = new ExpertNode(multiAgentService);
            ComposeNode composeNode = new ComposeNode(multiAgentService, llmClient);
            ValidateNode validateNode = new ValidateNode(answerVerifier);
            HumanGateNode humanGateNode = new HumanGateNode();
            EndNode endNode = new EndNode();

            StateGraph graph = new StateGraph(stateKeys())
                    .addNode("loadState", AsyncNodeAction.node_async(new CheckpointNode(
                            "loadState", workflowRepository, loadStateNode::apply, properties)))
                    .addNode("plan", AsyncNodeAction.node_async(new CheckpointNode(
                            "plan", workflowRepository, planNode::apply, properties)))
                    .addNode("expert", AsyncNodeAction.node_async(new CheckpointNode(
                            "expert", workflowRepository, expertNode::apply, properties)))
                    .addNode("compose", AsyncNodeAction.node_async(new CheckpointNode(
                            "compose", workflowRepository, composeNode::apply, properties)))
                    .addNode("validate", AsyncNodeAction.node_async(new CheckpointNode(
                            "validate", workflowRepository, validateNode::apply, properties)))
                    .addNode("humanGate", AsyncNodeAction.node_async(new CheckpointNode(
                            "humanGate", workflowRepository, humanGateNode::apply, properties)))
                    .addNode("end", AsyncNodeAction.node_async(new CheckpointNode(
                            "end", workflowRepository, endNode::apply, properties)));

            graph.addEdge(StateGraph.START, "loadState");
            graph.addEdge("loadState", "plan");
            graph.addConditionalEdges("plan",
                    AsyncEdgeAction.edge_async(state -> NodeValues.roles(state).isEmpty() ? "human" : "experts"),
                    Map.of("human", "humanGate", "experts", "expert"));
            graph.addConditionalEdges("expert",
                    AsyncEdgeAction.edge_async(state -> NodeValues.intValue(state, "successCount", 0) > 0
                            ? "compose" : "human"),
                    Map.of("compose", "compose", "human", "humanGate"));
            graph.addEdge("compose", "validate");
            int maxIterations = Math.max(1, properties.getMaxIterations());
            graph.addConditionalEdges("validate",
                    AsyncEdgeAction.edge_async(state -> {
                        if (NodeValues.bool(state, "needHuman")) {
                            return "human";
                        }
                        if (NodeValues.bool(state, "validationPassed")) {
                            return "end";
                        }
                        return NodeValues.intValue(state, "iterations", 0) < maxIterations ? "retry" : "human";
                    }),
                    Map.of("human", "humanGate", "end", "end", "retry", "plan"));
            graph.addEdge("humanGate", "end");
            graph.addEdge("end", StateGraph.END);
            return graph.compile(CompileConfig.builder()
                    .recursionLimit(Math.max(24, maxIterations * 10 + 8))
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("构建多 Agent 状态图失败: " + e.getMessage(), e);
        }
    }

    @Override
    public WorkflowResult orchestrate(WorkflowState state) {
        if (state == null || state.getMessage() == null || state.getMessage().trim().isEmpty()) {
            throw new IllegalArgumentException("用户问题不能为空");
        }
        if (!llmClient.enabled()) {
            throw new IllegalStateException("模型未启用，多 Agent 图编排需要 DEEPSEEK_API_KEY");
        }
        AgentCollabRun run = null;
        AgentWorkflowRun workflowRun = null;
        WorkflowState initialWorkflowState = null;
        Long workflowRunId = null;
        try {
            Long userId = state.getUserId() == null ? 5L : state.getUserId();
            run = multiAgentService.createRun(userId, state.getMessage());
            initialWorkflowState = WorkflowState.builder()
                    .userId(userId)
                    .storeId(state.getStoreId())
                    .conversationId(state.getConversationId())
                    .message(state.getMessage())
                    .traceId(state.getTraceId())
                    .metadata(state.getMetadata() == null ? new LinkedHashMap<>() : state.getMetadata())
                    .build();
            if (workflowRepository != null) {
                workflowRun = workflowRepository.createRun(initialWorkflowState);
                workflowRunId = workflowRun.getId();
                workflowRepository.linkCollabRun(workflowRunId, run.getId());
            }

            Map<String, Object> input = new LinkedHashMap<>();
            input.put("userId", userId);
            if (state.getStoreId() != null) {
                input.put("storeId", state.getStoreId());
            }
            input.put("message", state.getMessage());
            if (state.getMetadata() != null) {
                if (state.getMetadata().get("domains") != null) {
                    input.put("domains", state.getMetadata().get("domains"));
                }
                if (state.getMetadata().get("requiredRoles") != null) {
                    input.put("requiredRoles", state.getMetadata().get("requiredRoles"));
                }
            }
            input.put("runId", run.getId() == null ? 0L : run.getId());
            if (workflowRunId != null) {
                input.put("workflowRunId", workflowRunId);
            }
            String traceId = workflowRun != null ? workflowRun.getTraceId() : state.getTraceId();
            if (traceId != null) {
                input.put("traceId", traceId);
            }
            if (state.getConversationId() != null) {
                input.put("conversationId", state.getConversationId());
            }

            Optional<OverAllState> resultOpt = compiledGraph.invoke(input,
                    RunnableConfig.builder().threadId("workflow-" + run.getId()).build());
            if (resultOpt.isEmpty()) {
                throw new IllegalStateException("状态图返回空状态");
            }
            OverAllState resultState = resultOpt.get();
            List<Map<String, Object>> agents = NodeValues.agents(resultState);
            boolean degraded = NodeValues.bool(resultState, "degraded");
            boolean needHuman = NodeValues.bool(resultState, "needHuman");
            String status = NodeValues.string(resultState, "status", degraded ? "DEGRADED" : "SUCCEEDED");
            String plan = NodeValues.string(resultState, "plan", "");
            String answer = NodeValues.string(resultState, "answer", "");
            if (needHuman) {
                degraded = true;
                if ("SUCCEEDED".equals(status)) {
                    status = "DEGRADED";
                }
            }
            multiAgentService.finishRun(run, plan, agents, answer, status);

            WorkflowState finalState = null;
            if (workflowRunId != null && workflowRepository != null) {
                finalState = GraphStateAdapter.toWorkflowState(resultState, Collections.emptyMap(), workflowRunId);
                finalState.setPlan(plan);
                finalState.setAgents(agents);
                finalState.setResult(answer);
                finalState.setStatus(status);
                finalState.setDegraded(degraded);
                finalState.setSuccessCount(NodeValues.intValue(resultState, "successCount", 0));
                finalState.setFailedCount(NodeValues.intValue(resultState, "failedCount", 0));
                finalState.setAttempts(NodeValues.intValue(resultState, "attempts",
                        multiAgentService.getSpecialistMaxAttempts()));
                finalState.setNeedHuman(needHuman);
                workflowRepository.finishRun(workflowRunId, status, finalState, null);
            }

            log.info("graph workflow completed runId={} workflowRunId={} status={} successCount={} failedCount={} needHuman={} iter={}",
                    run.getId(), workflowRunId, status, NodeValues.intValue(resultState, "successCount", 0),
                    NodeValues.intValue(resultState, "failedCount", 0),
                    needHuman, NodeValues.intValue(resultState, "iterations", 1));
            return WorkflowResult.builder()
                    .id(run.getId())
                    .plan(plan)
                    .agents(agents)
                    .result(answer)
                    .status(status)
                    .degraded(degraded)
                    .successCount(NodeValues.intValue(resultState, "successCount", 0))
                    .failedCount(NodeValues.intValue(resultState, "failedCount", 0))
                    .attempts(NodeValues.intValue(resultState, "attempts", multiAgentService.getSpecialistMaxAttempts()))
                    .traceId(workflowRun != null ? workflowRun.getTraceId() : "graph-" + run.getId())
                    .runId(workflowRunId != null ? String.valueOf(workflowRunId)
                            : (run.getId() == null ? null : String.valueOf(run.getId())))
                    .needHuman(needHuman)
                    .build();
        } catch (Exception e) {
            String error = errorOf(e);
            log.warn("graph workflow failed, fallback to custom engine: {}", error);
            if (workflowRunId != null && workflowRepository != null) {
                try {
                    WorkflowState failedState = workflowRepository.loadState(workflowRunId);
                    if (failedState == null) {
                        failedState = initialWorkflowState;
                    }
                    if (failedState != null) {
                        failedState.setStatus(WorkflowRepository.STATUS_FAILED);
                        failedState.setError(error);
                        failedState.setDegraded(true);
                    }
                    workflowRepository.finishRun(workflowRunId, WorkflowRepository.STATUS_FAILED, failedState, error);
                } catch (Exception markError) {
                    log.warn("mark workflow run failed error runId={} error={}", workflowRunId, markError.getMessage());
                }
            }
            if (run != null) {
                try {
                    multiAgentService.finishRun(run, "", Collections.emptyList(), "", "FAILED");
                } catch (Exception ignored) {
                }
            }
            return new CustomMultiAgentOrchestrator(multiAgentService).orchestrate(state);
        }
    }

    private String errorOf(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = e.getClass().getSimpleName();
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }

    @Override
    public List<AgentCollabRun> listRuns(Long userId) {
        return multiAgentService.list(userId);
    }

    /**
     * Phase 4 Step 4：从最近 checkpoint 继续执行。
     *
     * <p>并发/幂等控制：先用「userId + 当前状态 + 可选 version」CAS 把 run 置为 RUNNING，
     * 只有一个请求能拿到执行权；其余请求会返回已完成的既有结果，或提示正在执行。
     * 续跑时跳过已成功节点，从最近 checkpoint 的下一节点开始，不会重复调用前面的 LLM/工具。</p>
     */
    @Override
    public WorkflowResult resume(Long runId, Long userId, Integer expectedVersion) {
        if (workflowRepository == null) {
            throw new BaseException("当前工作流引擎不支持工作流恢复");
        }
        if (runId == null || userId == null) {
            throw new BaseException("runId/userId 不能为空");
        }
        AgentWorkflowRun run = workflowRepository.getRunForUser(runId, userId);
        if (run == null) {
            throw new BaseException("工作流运行不存在或无权访问");
        }
        if (isTerminal(run.getStatus())) {
            return existingResult(run, "工作流已结束，返回已有结果");
        }
        if (!WorkflowRepository.STATUS_PAUSED_HUMAN.equals(run.getStatus())
                && !WorkflowRepository.STATUS_FAILED.equals(run.getStatus())) {
            throw new BaseException("工作流当前状态为 " + run.getStatus()
                    + "，无法恢复（仅支持 PAUSED_HUMAN/FAILED）");
        }
        boolean acquired = workflowRepository.casResume(runId, userId, run.getStatus(),
                expectedVersion, WorkflowRepository.STATUS_RUNNING, null);
        if (!acquired) {
            AgentWorkflowRun latest = workflowRepository.getRunForUser(runId, userId);
            if (latest != null && isTerminal(latest.getStatus())) {
                return existingResult(latest, "另一恢复请求已完成，返回已有结果");
            }
            throw new BaseException("工作流正在恢复中或状态/版本已变化，请稍后重试");
        }
        AgentWorkflowRun executing = workflowRepository.getRunForUser(runId, userId);
        if (executing == null) {
            executing = run;
        }
        executing.setStatus(WorkflowRepository.STATUS_RUNNING);
        return continueRun(executing);
    }

    private boolean isTerminal(String status) {
        return WorkflowRepository.STATUS_SUCCEEDED.equals(status)
                || WorkflowRepository.STATUS_DEGRADED.equals(status)
                || WorkflowRepository.STATUS_CANCELLED.equals(status);
    }

    private WorkflowResult existingResult(AgentWorkflowRun run, String reason) {
        WorkflowState state = null;
        try {
            state = workflowRepository.loadState(run.getId());
        } catch (Exception e) {
            log.warn("load existing workflow result failed runId={} error={}", run.getId(), e.getMessage());
        }
        Long collabId = run.getAgentCollabRunId();
        if (collabId == null && state != null && state.getMetadata() != null) {
            collabId = parseLong(state.getMetadata().get("collabRunId"));
        }
        String status = run.getStatus() != null ? run.getStatus()
                : (state == null ? WorkflowRepository.STATUS_SUCCEEDED : state.getStatus());
        String plan = state != null && state.getPlan() != null ? state.getPlan() : run.getPlanJson();
        List<Map<String, Object>> agents = state != null && state.getAgents() != null
                ? state.getAgents() : Collections.emptyList();
        String result = state != null && state.getResult() != null ? state.getResult() : run.getResult();
        int successCount = state != null && state.getSuccessCount() != null ? state.getSuccessCount() : 0;
        int failedCount = state != null && state.getFailedCount() != null ? state.getFailedCount() : 0;
        int attempts = state != null && state.getAttempts() != null ? state.getAttempts() : 0;
        boolean needHuman = state != null && Boolean.TRUE.equals(state.getNeedHuman());
        log.info("workflow resume idempotent hit runId={} status={} reason={}", run.getId(), status, reason);
        return WorkflowResult.builder()
                .id(collabId)
                .plan(plan == null ? "" : plan)
                .agents(agents)
                .result(result == null ? "" : result)
                .status(status)
                .degraded(WorkflowRepository.STATUS_DEGRADED.equals(status)
                        || (state != null && Boolean.TRUE.equals(state.getDegraded())))
                .successCount(successCount)
                .failedCount(failedCount)
                .attempts(attempts)
                .traceId(run.getTraceId() != null ? run.getTraceId()
                        : (state == null ? null : state.getTraceId()))
                .runId(String.valueOf(run.getId()))
                .needHuman(needHuman)
                .humanTaskId(state == null ? null : state.getHumanTaskId())
                .build();
    }

    private WorkflowResult continueRun(AgentWorkflowRun run) {
        Long runId = run.getId();
        WorkflowState saved = workflowRepository.loadState(runId);
        if (saved == null) {
            throw new BaseException("工作流状态不存在，无法恢复");
        }
        Map<String, Object> stateMap = GraphStateAdapter.toGraphState(saved, run);
        AgentWorkflowCheckpoint latest = workflowRepository.latestCheckpoint(runId);
        String next = latest == null ? "loadState" : nextNodeAfter(latest.getNodeName(), stateMap);
        Long collabId = run.getAgentCollabRunId();
        if (collabId == null) {
            collabId = parseLong(stateMap.get("runId"));
        }
        String threadId = "workflow-" + (collabId == null ? runId : collabId);
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
        try {
            while (next != null) {
                AsyncNodeActionWithConfig action = compiledGraph.getNodeAction(next);
                if (action == null) {
                    throw new IllegalStateException("状态图节点不存在: " + next);
                }
                OverAllState inputState = new OverAllState(new LinkedHashMap<>(stateMap));
                CompletableFuture<Map<String, Object>> future = action.apply(inputState, config);
                Map<String, Object> out = future == null ? null : future.get();
                if (out != null) {
                    stateMap.putAll(out);
                }
                next = "end".equals(next) ? null : nextNodeAfter(next, stateMap);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String error = errorOf(e);
            log.warn("workflow resume failed runId={} error={}", runId, error);
            try {
                WorkflowState failed = workflowRepository.loadState(runId);
                if (failed == null) {
                    failed = saved;
                }
                if (failed != null) {
                    failed.setStatus(WorkflowRepository.STATUS_FAILED);
                    failed.setError(error);
                    failed.setDegraded(true);
                }
                workflowRepository.finishRun(runId, WorkflowRepository.STATUS_FAILED, failed, error);
            } catch (Exception markError) {
                log.warn("mark resumed workflow failed error runId={} error={}", runId, markError.getMessage());
            }
            throw new BaseException("工作流恢复失败: " + error);
        }
        return finishResumed(run, stateMap, collabId);
    }

    private String nextNodeAfter(String node, Map<String, Object> data) {
        if (node == null) {
            return "loadState";
        }
        return switch (node) {
            case "loadState" -> "plan";
            case "plan" -> listSize(data.get("roles")) == 0 ? "humanGate" : "expert";
            case "expert" -> intValue(data.get("successCount"), 0) > 0 ? "compose" : "humanGate";
            case "compose" -> "validate";
            case "validate" -> {
                if (boolValue(data.get("needHuman"))) {
                    yield "humanGate";
                }
                if (boolValue(data.get("validationPassed"))) {
                    yield "end";
                }
                int maxIterations = Math.max(1, properties.getMaxIterations());
                yield intValue(data.get("iterations"), 0) < maxIterations ? "plan" : "humanGate";
            }
            case "humanGate" -> "end";
            case "end" -> null;
            default -> throw new IllegalStateException("未知工作流节点: " + node);
        };
    }

    private WorkflowResult finishResumed(AgentWorkflowRun run, Map<String, Object> stateMap, Long collabId) {
        Long runId = run.getId();
        OverAllState finalOverAll = new OverAllState(new LinkedHashMap<>(stateMap));
        WorkflowState finalState = GraphStateAdapter.toWorkflowState(finalOverAll, Collections.emptyMap(), runId);
        boolean needHuman = boolValue(stateMap.get("needHuman"));
        boolean degraded = boolValue(stateMap.get("degraded"));
        String status = stringValue(stateMap.get("status"), degraded
                ? WorkflowRepository.STATUS_DEGRADED : WorkflowRepository.STATUS_SUCCEEDED);
        if (needHuman) {
            degraded = true;
            if (WorkflowRepository.STATUS_SUCCEEDED.equals(status)) {
                status = WorkflowRepository.STATUS_DEGRADED;
            }
        }
        finalState.setStatus(status);
        finalState.setDegraded(degraded);
        finalState.setNeedHuman(needHuman);
        if (finalState.getTraceId() == null) {
            finalState.setTraceId(run.getTraceId());
        }
        if (finalState.getConversationId() == null) {
            finalState.setConversationId(run.getConversationId());
        }
        String plan = finalState.getPlan() == null ? "" : finalState.getPlan();
        List<Map<String, Object>> agents = finalState.getAgents() == null
                ? Collections.emptyList() : finalState.getAgents();
        String answer = finalState.getResult() == null ? "" : finalState.getResult();
        int successCount = finalState.getSuccessCount() == null ? 0 : finalState.getSuccessCount();
        int failedCount = finalState.getFailedCount() == null ? 0 : finalState.getFailedCount();
        int attempts = finalState.getAttempts() == null
                ? multiAgentService.getSpecialistMaxAttempts() : finalState.getAttempts();
        if (collabId != null) {
            try {
                AgentCollabRun legacy = AgentCollabRun.builder()
                        .id(collabId).userId(run.getUserId()).message(run.getMessage())
                        .status("RUNNING").build();
                multiAgentService.finishRun(legacy, plan, agents, answer, status);
            } catch (Exception e) {
                log.warn("update legacy collab run after resume failed runId={} collabId={} error={}",
                        runId, collabId, e.getMessage());
            }
        }
        workflowRepository.finishRun(runId, status, finalState, null);
        log.info("workflow resumed runId={} status={} successCount={} failedCount={} needHuman={}",
                runId, status, successCount, failedCount, needHuman);
        return WorkflowResult.builder()
                .id(collabId)
                .plan(plan)
                .agents(agents)
                .result(answer)
                .status(status)
                .degraded(degraded)
                .successCount(successCount)
                .failedCount(failedCount)
                .attempts(attempts)
                .traceId(run.getTraceId() != null ? run.getTraceId() : finalState.getTraceId())
                .runId(String.valueOf(runId))
                .needHuman(needHuman)
                .humanTaskId(finalState.getHumanTaskId())
                .build();
    }

    private Long parseLong(Object value) {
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

    private int listSize(Object value) {
        return value instanceof List<?> list ? list.size() : 0;
    }

    private int intValue(Object value, int defaultValue) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
            }
        }
        return defaultValue;
    }

    private boolean boolValue(Object value) {
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(String.valueOf(value));
    }

    private String stringValue(Object value, String defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        String text = String.valueOf(value);
        return text.trim().isEmpty() ? defaultValue : text;
    }
}
