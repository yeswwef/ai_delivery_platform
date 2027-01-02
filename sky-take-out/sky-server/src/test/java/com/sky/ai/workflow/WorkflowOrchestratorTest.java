package com.sky.ai.workflow;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.service.MultiAgentService;
import com.sky.ai.router.ChatContext;
import com.sky.ai.router.ChatResult;
import com.sky.ai.router.RouteDecision;
import com.sky.ai.router.WorkflowHandler;
import com.sky.service.StoreQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 1：custom 编排器包装回归测试 + WorkflowHandler 依赖接口测试。
 */
class WorkflowOrchestratorTest {

    private MultiAgentService multiAgentService;
    private CustomMultiAgentOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        multiAgentService = mock(MultiAgentService.class);
        orchestrator = new CustomMultiAgentOrchestrator(multiAgentService);
    }

    @Test
    void customOrchestratorDelegatesAndPreservesLegacyMap() {
        List<Map<String, Object>> agents = new ArrayList<>();
        Map<String, Object> agent = new LinkedHashMap<>();
        agent.put("role", "ORDER");
        agent.put("status", "SUCCESS");
        agent.put("attempts", 1);
        agents.add(agent);

        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("id", 42L);
        legacy.put("plan", "{\"agents\":[\"ORDER\"]}");
        legacy.put("agents", agents);
        legacy.put("result", "综合结论");
        legacy.put("status", "SUCCEEDED");
        legacy.put("degraded", false);
        legacy.put("successCount", 1);
        legacy.put("failedCount", 0);
        legacy.put("attempts", 2);
        when(multiAgentService.collab(5L, 2L, "帮我查订单和退款", Collections.emptyList())).thenReturn(legacy);

        WorkflowState state = WorkflowState.builder()
                .userId(5L).storeId(2L).message("帮我查订单和退款").build();
        WorkflowResult result = orchestrator.orchestrate(state);

        verify(multiAgentService).collab(5L, 2L, "帮我查订单和退款", Collections.emptyList());
        assertEquals(42L, result.getId());
        assertEquals("{\"agents\":[\"ORDER\"]}", result.getPlan());
        assertEquals("综合结论", result.getResult());
        assertEquals("SUCCEEDED", result.getStatus());
        assertFalse(result.isDegraded());
        assertEquals(1, result.getSuccessCount());
        assertEquals(0, result.getFailedCount());
        assertEquals(2, result.getAttempts());
        assertEquals(legacy, result.toMap());
    }

    @Test
    void listRunsDelegatesToLegacyService() {
        List<AgentCollabRun> runs = Collections.singletonList(AgentCollabRun.builder().id(1L).userId(5L).build());
        when(multiAgentService.list(5L)).thenReturn(runs);

        assertSame(runs, orchestrator.listRuns(5L));
        verify(multiAgentService).list(5L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void workflowHandlerUsesOrchestratorResult() {
        MultiAgentOrchestrator mockOrchestrator = mock(MultiAgentOrchestrator.class);
        StoreQueryService storeQueryService = mock(StoreQueryService.class);
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("role", "ORDER");
        WorkflowResult wf = WorkflowResult.builder()
                .result("订单还在配送中。")
                .agents(Arrays.asList(trace))
                .build();
        when(mockOrchestrator.orchestrate(org.mockito.ArgumentMatchers.any(WorkflowState.class))).thenReturn(wf);

        WorkflowHandler handler = new WorkflowHandler(mockOrchestrator, storeQueryService);
        ChatResult result = handler.handle(
                ChatContext.builder().userId(5L).storeId(2L).message("订单到哪了").build(),
                RouteDecision.builder().route("WORKFLOW").build());

        assertEquals("订单还在配送中。", result.getAnswer());
        assertEquals("WorkflowHandler", result.getHandler());
        assertEquals("WORKFLOW", result.getRoute());
        assertEquals(1, result.getTraces().size());
        assertEquals("ORDER", result.getTraces().get(0).get("role"));
        verify(mockOrchestrator).orchestrate(org.mockito.ArgumentMatchers.any(WorkflowState.class));
    }

    @Test
    void workflowHandlerFallsBackToStoreFactWhenOrchestratorFails() {
        MultiAgentOrchestrator mockOrchestrator = mock(MultiAgentOrchestrator.class);
        StoreQueryService storeQueryService = mock(StoreQueryService.class);
        when(mockOrchestrator.orchestrate(org.mockito.ArgumentMatchers.any(WorkflowState.class)))
                .thenThrow(new RuntimeException("llm down"));
        when(storeQueryService.currentStoreFactAnswer(2L, "今天有什么活动"))
                .thenReturn("今天有满减活动。");

        WorkflowHandler handler = new WorkflowHandler(mockOrchestrator, storeQueryService);
        ChatResult result = handler.handle(
                ChatContext.builder().userId(5L).storeId(2L).message("今天有什么活动").build(),
                RouteDecision.builder().route("WORKFLOW").build());

        assertEquals("今天有满减活动。", result.getAnswer());
        assertTrue(result.getTraces().isEmpty());
    }
}

