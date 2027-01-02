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
import com.sky.ai.workflow.entity.AgentWorkflowRun;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
                "workflowRunId", "traceId", "plan", "roles", "agents", "successCount", "failedCount",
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
                            "loadState", workflowRepository, loadStateNode::apply)))
                    .addNode("plan", AsyncNodeAction.node_async(new CheckpointNode(
                            "plan", workflowRepository, planNode::apply)))
                    .addNode("expert", AsyncNodeAction.node_async(new CheckpointNode(
                            "expert", workflowRepository, expertNode::apply)))
                    .addNode("compose", AsyncNodeAction.node_async(new CheckpointNode(
                            "compose", workflowRepository, composeNode::apply)))
                    .addNode("validate", AsyncNodeAction.node_async(new CheckpointNode(
                            "validate", workflowRepository, validateNode::apply)))
                    .addNode("humanGate", AsyncNodeAction.node_async(new CheckpointNode(
                            "humanGate", workflowRepository, humanGateNode::apply)))
                    .addNode("end", AsyncNodeAction.node_async(new CheckpointNode(
                            "end", workflowRepository, endNode::apply)));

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
}
