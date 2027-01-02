package com.sky.ai.workflow;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;
import com.sky.ai.router.AnswerVerifier;
import com.sky.ai.router.ChatResult;
import com.sky.ai.workflow.entity.AgentWorkflowCheckpoint;
import com.sky.ai.workflow.entity.AgentWorkflowRun;
import com.sky.ai.workflow.graph.GraphMultiAgentOrchestrator;
import com.sky.exception.BaseException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GraphMultiAgentOrchestratorTest {

    private WorkflowProperties graphProperties() {
        WorkflowProperties properties = new WorkflowProperties();
        properties.setEngine("graph");
        properties.setMaxIterations(2);
        return properties;
    }

    private Map<String, Object> successTrace() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("role", "ORDER");
        item.put("roleName", "订单专家");
        item.put("answer", "订单事实结果");
        item.put("tools", "getLatestOrder");
        item.put("status", "SUCCESS");
        item.put("attempts", 1);
        item.put("error", "");
        return item;
    }

    private void stubCommon(MultiAgentService service, LlmClient llmClient, AnswerVerifier verifier,
                            AgentCollabRun run, List<Map<String, Object>> trace) {
        when(service.createRun(anyLong(), anyString())).thenReturn(run);
        when(service.plannerPrompt()).thenReturn("PLANNER");
        when(service.composerPrompt()).thenReturn("COMPOSER");
        when(service.parseRoles(anyString(), anyString(), anyList())).thenReturn(List.of("ORDER"));
        when(service.specialistPrompt(anyString())).thenReturn("SPECIALIST");
        when(service.roleName(anyString())).thenReturn("订单专家");
        when(service.getSpecialistMaxAttempts()).thenReturn(2);
        when(service.runParallelSpecialists(anyLong(), any(), anyLong(), anyList(), anyString(), anyString()))
                .thenReturn(trace);
        when(service.compactAnswer(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(llmClient.enabled()).thenReturn(true);
        when(llmClient.chat(anyString(), anyString())).thenAnswer(inv ->
                "PLANNER".equals(inv.getArgument(0)) ? "ROLE: ORDER" : "综合回答");
        when(verifier.verify(any(), any(), any())).thenAnswer(inv -> {
            ChatResult result = inv.getArgument(2);
            Map<String, Object> meta = new HashMap<>();
            meta.put("verified", true);
            result.setMeta(meta);
            return result;
        });
    }

    private WorkflowRepository stubRepository() {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.createRun(any(WorkflowState.class))).thenAnswer(inv -> {
            WorkflowState state = inv.getArgument(0);
            AgentWorkflowRun workflowRun = AgentWorkflowRun.builder()
                    .id(100L).userId(state.getUserId()).storeId(state.getStoreId())
                    .message(state.getMessage()).status("RUNNING").traceId("wf-test").build();
            state.setRunId("100");
            state.setTraceId("wf-test");
            return workflowRun;
        });
        when(repository.linkCollabRun(anyLong(), anyLong())).thenReturn(true);
        when(repository.startNodeRun(anyLong(), anyString(), anyInt())).thenReturn(1L);
        when(repository.saveCheckpoint(anyLong(), anyString(), any(WorkflowState.class))).thenAnswer(inv ->
                AgentWorkflowCheckpoint.builder().id(1L).runId(100L)
                        .nodeName(inv.getArgument(1)).version(1).build());
        when(repository.loadState(anyLong())).thenAnswer(inv -> WorkflowState.builder()
                .userId(5L).storeId(1L).message("帮我查订单").runId("100").traceId("wf-test").build());
        return repository;
    }

    @Test
    void graphOrchestratorRunsNodesAndPersistsResult() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = stubRepository();
        AgentCollabRun run = AgentCollabRun.builder().id(77L).userId(5L).message("帮我查订单再推荐菜").status("RUNNING").build();
        stubCommon(service, llmClient, verifier, run, List.of(successTrace()));

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        WorkflowResult result = orchestrator.orchestrate(WorkflowState.builder()
                .userId(5L).storeId(1L).message("帮我查订单再推荐菜").build());

        assertEquals(77L, result.getId());
        assertEquals("SUCCEEDED", result.getStatus());
        assertFalse(result.isDegraded());
        assertEquals("综合回答", result.getResult());
        assertEquals(1, result.getSuccessCount());
        assertEquals(0, result.getFailedCount());
        assertEquals(2, result.getAttempts());
        assertEquals(1, result.getAgents().size());
        verify(service).finishRun(eq(run), anyString(), anyList(), eq("综合回答"), eq("SUCCEEDED"));
        assertEquals(9, result.toMap().size());

        verify(repository).createRun(any(WorkflowState.class));
        verify(repository).linkCollabRun(100L, 77L);
        verify(repository).startNodeRun(100L, "plan", 1);
        ArgumentCaptor<WorkflowState> snapshotCaptor = ArgumentCaptor.forClass(WorkflowState.class);
        verify(repository).saveCheckpoint(eq(100L), eq("plan"), snapshotCaptor.capture());
        WorkflowState planSnapshot = snapshotCaptor.getValue();
        assertEquals("ROLE: ORDER", planSnapshot.getPlan());
        assertEquals("100", planSnapshot.getRunId());
        assertEquals("wf-test", planSnapshot.getTraceId());
        assertEquals(1, planSnapshot.getMetadata().get("iterations"));
        verify(repository, atLeastOnce()).finishNodeRun(eq(1L), eq("SUCCESS"), anyLong(), isNull());
        verify(repository).finishRun(eq(100L), eq("SUCCEEDED"), any(WorkflowState.class), isNull());
    }

    @Test
    void emptyPlanRoutesToHumanGateAndMarksDegraded() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = stubRepository();
        AgentCollabRun run = AgentCollabRun.builder().id(78L).userId(5L).message("复杂问题").status("RUNNING").build();
        stubCommon(service, llmClient, verifier, run, new ArrayList<>());
        when(service.parseRoles(anyString(), anyString(), anyList())).thenReturn(List.of());

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        WorkflowResult result = orchestrator.orchestrate(WorkflowState.builder()
                .userId(5L).storeId(1L).message("复杂问题").build());

        assertEquals("DEGRADED", result.getStatus());
        assertTrue(result.isDegraded());
        assertTrue(result.isNeedHuman());
        assertTrue(result.getResult().contains("转人工"));
        verify(service, never()).runParallelSpecialists(anyLong(), any(), anyLong(), anyList(), anyString(), anyString());
        verify(service).finishRun(eq(run), anyString(), anyList(), anyString(), eq("DEGRADED"));
        verify(repository).finishRun(eq(100L), eq("DEGRADED"), any(WorkflowState.class), isNull());
    }

    @Test
    void graphFailureFallsBackToCustomOrchestrator() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = stubRepository();
        AgentCollabRun run = AgentCollabRun.builder().id(79L).userId(5L).message("帮我查订单").status("RUNNING").build();
        stubCommon(service, llmClient, verifier, run, new ArrayList<>());
        when(service.runParallelSpecialists(anyLong(), any(), anyLong(), anyList(), anyString(), anyString()))
                .thenThrow(new RuntimeException("模拟图编排异常"));

        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("id", 80L);
        legacy.put("plan", "legacy-plan");
        legacy.put("agents", List.of(successTrace()));
        legacy.put("result", "custom 回退回答");
        legacy.put("status", "SUCCEEDED");
        legacy.put("degraded", false);
        legacy.put("successCount", 1);
        legacy.put("failedCount", 0);
        legacy.put("attempts", 2);
        when(service.collab(eq(5L), eq(1L), anyString(), anyList())).thenReturn(legacy);

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        WorkflowResult result = orchestrator.orchestrate(WorkflowState.builder()
                .userId(5L).storeId(1L).message("帮我查订单").build());

        assertNotNull(result);
        assertEquals(80L, result.getId());
        assertEquals("custom 回退回答", result.getResult());
        assertEquals("SUCCEEDED", result.getStatus());
        verify(service).finishRun(eq(run), anyString(), anyList(), anyString(), eq("FAILED"));
        verify(service).collab(eq(5L), eq(1L), anyString(), anyList());
        verify(repository).finishNodeRun(eq(1L), eq("FAILED"), anyLong(), anyString());
        verify(repository).finishRun(eq(100L), eq("FAILED"), any(WorkflowState.class), anyString());
    }

    @Test
    void resumeFromCheckpointContinuesOnlyRemainingNodes() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = stubRepository();
        AgentCollabRun legacy = AgentCollabRun.builder()
                .id(77L).userId(5L).message("帮我查订单再推荐菜").status("RUNNING").build();
        stubCommon(service, llmClient, verifier, legacy, List.of(successTrace()));
        when(llmClient.chat(anyString(), contains("订单事实结果"))).thenReturn("恢复后的回答");

        WorkflowState saved = WorkflowState.builder()
                .userId(5L).storeId(1L).message("帮我查订单再推荐菜")
                .runId("100").traceId("wf-test").plan("ROLE: ORDER")
                .agents(new ArrayList<>(List.of(successTrace())))
                .status("PAUSED_HUMAN").successCount(1).failedCount(0).attempts(1)
                .metadata(new LinkedHashMap<>(Map.of(
                        "roles", List.of("ORDER"), "iterations", 1,
                        "workflowRunId", 100L, "collabRunId", 77L)))
                .build();
        AgentWorkflowRun workflowRun = AgentWorkflowRun.builder()
                .id(100L).userId(5L).storeId(1L).message("帮我查订单再推荐菜")
                .agentCollabRunId(77L).status("PAUSED_HUMAN").version(2).traceId("wf-test").build();
        when(repository.getRunForUser(100L, 5L)).thenReturn(workflowRun);
        when(repository.casResume(100L, 5L, "PAUSED_HUMAN", 2, "RUNNING", null)).thenReturn(true);
        when(repository.loadState(100L)).thenReturn(saved);
        when(repository.latestCheckpoint(100L)).thenReturn(
                AgentWorkflowCheckpoint.builder().runId(100L).nodeName("expert").version(4).build());

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        WorkflowResult result = orchestrator.resume(100L, 5L, 2);

        assertEquals(77L, result.getId());
        assertEquals("100", result.getRunId());
        assertEquals("wf-test", result.getTraceId());
        assertEquals("SUCCEEDED", result.getStatus());
        assertEquals("恢复后的回答", result.getResult());
        assertFalse(result.isNeedHuman());
        verify(repository).casResume(100L, 5L, "PAUSED_HUMAN", 2, "RUNNING", null);
        verify(service, never()).runParallelSpecialists(
                anyLong(), any(), anyLong(), anyList(), anyString(), anyString());
        verify(repository).startNodeRun(100L, "compose", 1);
        verify(repository).saveCheckpoint(eq(100L), eq("compose"), any(WorkflowState.class));
        verify(repository).saveCheckpoint(eq(100L), eq("validate"), any(WorkflowState.class));
        verify(service).finishRun(any(AgentCollabRun.class), anyString(), anyList(),
                eq("恢复后的回答"), eq("SUCCEEDED"));
        verify(repository).finishRun(eq(100L), eq("SUCCEEDED"), any(WorkflowState.class), isNull());
    }

    @Test
    void resumeTerminalRunReturnsExistingResultWithoutExecuting() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = mock(WorkflowRepository.class);
        AgentWorkflowRun finished = AgentWorkflowRun.builder()
                .id(100L).userId(5L).storeId(1L).message("帮我查订单")
                .agentCollabRunId(77L).status("SUCCEEDED").traceId("wf-test").build();
        when(repository.getRunForUser(100L, 5L)).thenReturn(finished);
        when(repository.loadState(100L)).thenReturn(WorkflowState.builder()
                .userId(5L).message("帮我查订单").runId("100").traceId("wf-test")
                .plan("ROLE: ORDER").result("已有答案").status("SUCCEEDED")
                .successCount(1).failedCount(0).attempts(1).build());

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        WorkflowResult result = orchestrator.resume(100L, 5L, 2);

        assertEquals(77L, result.getId());
        assertEquals("100", result.getRunId());
        assertEquals("SUCCEEDED", result.getStatus());
        assertEquals("已有答案", result.getResult());
        verify(repository, never()).casResume(anyLong(), anyLong(), anyString(), any(), anyString(), any());
        verify(repository, never()).startNodeRun(anyLong(), anyString(), anyInt());
        verify(llmClient, never()).chat(anyString(), anyString());
        verify(service, never()).finishRun(any(AgentCollabRun.class), anyString(), anyList(), anyString(), anyString());
    }

    @Test
    void resumeRejectsConcurrentCasConflict() {
        MultiAgentService service = mock(MultiAgentService.class);
        LlmClient llmClient = mock(LlmClient.class);
        AnswerVerifier verifier = mock(AnswerVerifier.class);
        WorkflowRepository repository = stubRepository();
        AgentWorkflowRun paused = AgentWorkflowRun.builder()
                .id(100L).userId(5L).storeId(1L).message("帮我查订单")
                .agentCollabRunId(77L).status("PAUSED_HUMAN").version(2).traceId("wf-test").build();
        when(repository.getRunForUser(100L, 5L)).thenReturn(paused);
        when(repository.casResume(100L, 5L, "PAUSED_HUMAN", 2, "RUNNING", null)).thenReturn(false);

        GraphMultiAgentOrchestrator orchestrator = new GraphMultiAgentOrchestrator(
                service, llmClient, verifier, repository, graphProperties());
        assertThrows(BaseException.class, () -> orchestrator.resume(100L, 5L, 2));
        verify(repository, never()).startNodeRun(anyLong(), anyString(), anyInt());
        verify(service, never()).finishRun(any(AgentCollabRun.class), anyString(), anyList(), anyString(), anyString());
    }
}

