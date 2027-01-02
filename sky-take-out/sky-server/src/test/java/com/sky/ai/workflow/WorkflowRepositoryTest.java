package com.sky.ai.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.workflow.entity.AgentWorkflowCheckpoint;
import com.sky.ai.workflow.entity.AgentWorkflowNodeRun;
import com.sky.ai.workflow.entity.AgentWorkflowRun;
import com.sky.ai.workflow.mapper.AgentWorkflowCheckpointMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowHumanTaskMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowNodeRunMapper;
import com.sky.ai.workflow.mapper.AgentWorkflowRunMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkflowRepositoryTest {

    private AgentWorkflowRunMapper runMapper;
    private AgentWorkflowCheckpointMapper checkpointMapper;
    private AgentWorkflowNodeRunMapper nodeRunMapper;
    private AgentWorkflowHumanTaskMapper humanTaskMapper;
    private WorkflowRepository repository;

    @BeforeEach
    void setUp() {
        runMapper = mock(AgentWorkflowRunMapper.class);
        checkpointMapper = mock(AgentWorkflowCheckpointMapper.class);
        nodeRunMapper = mock(AgentWorkflowNodeRunMapper.class);
        humanTaskMapper = mock(AgentWorkflowHumanTaskMapper.class);
        repository = new WorkflowRepository(runMapper, checkpointMapper, nodeRunMapper, humanTaskMapper, new ObjectMapper());
    }

    @Test
    void serializeAndDeserializeStatePreservesComplexFields() {
        Map<String, Object> agent = new LinkedHashMap<>();
        agent.put("role", "ORDER");
        agent.put("status", "SUCCESS");
        List<Map<String, Object>> agents = new ArrayList<>();
        agents.add(agent);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("iterations", 2);
        WorkflowState state = WorkflowState.builder()
                .userId(5L).storeId(1L).message("帮我查订单").conversationId("conv-1")
                .runId("12").traceId("wf-abc").plan("ORDER,REFUND")
                .agents(agents).result("结果").status("SUCCEEDED").degraded(false)
                .successCount(2).failedCount(0).attempts(1)
                .needHuman(false).humanTaskId(33L).metadata(metadata).build();

        String json = repository.serializeState(state);
        assertNotNull(json);
        WorkflowState restored = repository.deserializeState(json);

        assertNotNull(restored);
        assertEquals(5L, restored.getUserId());
        assertEquals(1L, restored.getStoreId());
        assertEquals("帮我查订单", restored.getMessage());
        assertEquals("12", restored.getRunId());
        assertEquals("wf-abc", restored.getTraceId());
        assertEquals("ORDER,REFUND", restored.getPlan());
        assertEquals(1, restored.getAgents().size());
        assertEquals("ORDER", restored.getAgents().get(0).get("role"));
        assertEquals("SUCCEEDED", restored.getStatus());
        assertEquals(2, restored.getMetadata().get("iterations"));
        assertEquals(33L, restored.getHumanTaskId());
        assertNull(repository.deserializeState(""));
    }

    @Test
    void createRunInsertsRunAndStoresInitialStateJson() {
        doAnswer(invocation -> {
            AgentWorkflowRun run = invocation.getArgument(0);
            run.setId(77L);
            return 1;
        }).when(runMapper).insert(any(AgentWorkflowRun.class));
        when(runMapper.updateProgress(any(AgentWorkflowRun.class))).thenReturn(1);
        WorkflowState state = WorkflowState.builder()
                .userId(5L).storeId(1L).message("你好").conversationId("conv-2").build();

        AgentWorkflowRun run = repository.createRun(state);

        assertEquals(77L, run.getId());
        assertEquals("RUNNING", run.getStatus());
        assertTrue(run.getTraceId().startsWith("wf-"));
        assertEquals("77", state.getRunId());
        assertEquals("RUNNING", state.getStatus());
        assertNotNull(run.getStateJson());
        WorkflowState stored = repository.deserializeState(run.getStateJson());
        assertNotNull(stored);
        assertEquals("77", stored.getRunId());
        verify(runMapper).insert(any(AgentWorkflowRun.class));
        verify(runMapper).updateProgress(any(AgentWorkflowRun.class));
    }

    @Test
    void createRunRejectsBlankMessage() {
        WorkflowState state = WorkflowState.builder().userId(5L).message(" ").build();
        assertThrows(IllegalArgumentException.class, () -> repository.createRun(state));
    }

    @Test
    void saveCheckpointIncrementsVersionAndUpdatesRunProgress() {
        AgentWorkflowRun run = AgentWorkflowRun.builder().id(7L).userId(5L).storeId(1L).build();
        when(runMapper.getById(7L)).thenReturn(run);
        when(checkpointMapper.latestByRun(7L))
                .thenReturn(AgentWorkflowCheckpoint.builder().id(1L).runId(7L).version(2).build());
        when(checkpointMapper.insert(any(AgentWorkflowCheckpoint.class))).thenAnswer(invocation -> {
            AgentWorkflowCheckpoint cp = invocation.getArgument(0);
            cp.setId(10L);
            return 1;
        });
        when(runMapper.updateProgress(any(AgentWorkflowRun.class))).thenReturn(1);
        WorkflowState state = WorkflowState.builder()
                .userId(5L).storeId(1L).message("查订单").runId("7").traceId("wf-7")
                .plan("ORDER").status("RUNNING").metadata(new LinkedHashMap<>(Map.of("iterations", 2))).build();

        AgentWorkflowCheckpoint cp = repository.saveCheckpoint(7L, "plan", state);

        assertEquals(10L, cp.getId());
        assertEquals(3, cp.getVersion());
        assertEquals("plan", cp.getNodeName());
        assertNotNull(cp.getStateJson());
        assertEquals("7", repository.deserializeState(cp.getStateJson()).getRunId());
        ArgumentCaptor<AgentWorkflowRun> progressCaptor = ArgumentCaptor.forClass(AgentWorkflowRun.class);
        verify(runMapper).updateProgress(progressCaptor.capture());
        AgentWorkflowRun progress = progressCaptor.getValue();
        assertEquals("plan", progress.getCurrentNode());
        assertEquals(2, progress.getIterations());
        assertEquals("ORDER", progress.getPlanJson());
        assertEquals("wf-7", progress.getTraceId());
    }

    @Test
    void loadStateUsesLatestCheckpointThenRunStateFallback() {
        WorkflowState checkpointState = WorkflowState.builder().userId(5L).message("来自checkpoint").runId("8").build();
        String checkpointJson = repository.serializeState(checkpointState);
        AgentWorkflowRun run = AgentWorkflowRun.builder().id(8L).userId(5L)
                .stateJson(repository.serializeState(WorkflowState.builder().userId(5L).message("来自run").build())).build();
        when(runMapper.getById(8L)).thenReturn(run);
        when(checkpointMapper.latestByRun(8L)).thenReturn(
                AgentWorkflowCheckpoint.builder().runId(8L).nodeName("compose").stateJson(checkpointJson).version(1).build());

        WorkflowState state = repository.loadState(8L);
        assertEquals("来自checkpoint", state.getMessage());
        assertEquals("8", state.getRunId());

        when(checkpointMapper.latestByRun(8L)).thenReturn(null);
        WorkflowState fallback = repository.loadState(8L);
        assertEquals("来自run", fallback.getMessage());
    }

    @Test
    void startAndFinishNodeRunDelegateAndNormalizeAttempt() {
        when(nodeRunMapper.insert(any(AgentWorkflowNodeRun.class))).thenAnswer(invocation -> {
            AgentWorkflowNodeRun node = invocation.getArgument(0);
            node.setId(88L);
            return 1;
        });

        Long id = repository.startNodeRun(7L, "plan", 0);
        assertEquals(88L, id);
        ArgumentCaptor<AgentWorkflowNodeRun> nodeCaptor = ArgumentCaptor.forClass(AgentWorkflowNodeRun.class);
        verify(nodeRunMapper).insert(nodeCaptor.capture());
        assertEquals(1, nodeCaptor.getValue().getAttempt());
        assertEquals("RUNNING", nodeCaptor.getValue().getStatus());

        repository.finishNodeRun(88L, "SUCCESS", 123L, null);
        verify(nodeRunMapper).finish(88L, "SUCCESS", 123, null);
    }

    @Test
    void linkCollabRunUpdatesOnlyCollabRunId() {
        when(runMapper.updateProgress(any(AgentWorkflowRun.class))).thenReturn(1);
        assertTrue(repository.linkCollabRun(7L, 88L));
        ArgumentCaptor<AgentWorkflowRun> captor = ArgumentCaptor.forClass(AgentWorkflowRun.class);
        verify(runMapper).updateProgress(captor.capture());
        assertEquals(7L, captor.getValue().getId());
        assertEquals(88L, captor.getValue().getAgentCollabRunId());
        assertFalse(repository.linkCollabRun(null, 88L));
        assertFalse(repository.linkCollabRun(7L, null));
    }

    @Test
    void finishRunAndCasStatusDelegate() {
        when(runMapper.finish(eq(9L), eq("SUCCEEDED"), eq("答案"), anyString(), isNull())).thenReturn(1);
        when(runMapper.casStatus(9L, "RUNNING", "FAILED", "boom")).thenReturn(1);
        WorkflowState state = WorkflowState.builder().runId("9").result("答案").status("RUNNING").build();

        assertTrue(repository.finishRun(9L, "SUCCEEDED", state, null));
        assertEquals("SUCCEEDED", state.getStatus());
        assertTrue(repository.casStatus(9L, "RUNNING", "FAILED", "boom"));
        assertFalse(repository.finishRun(10L, "SUCCEEDED", null, null));
        verify(runMapper).casStatus(9L, "RUNNING", "FAILED", "boom");
    }

    @Test
    void listStaleRunningRunsDelegatesWithClampedLimit() {
        LocalDateTime before = LocalDateTime.now().minusMinutes(5);
        AgentWorkflowRun run = AgentWorkflowRun.builder().id(31L).userId(5L).status("RUNNING").build();
        when(runMapper.listStaleRunning(before, 500)).thenReturn(List.of(run));

        List<AgentWorkflowRun> stale = repository.listStaleRunningRuns(before, 1000);

        assertEquals(1, stale.size());
        assertEquals(31L, stale.get(0).getId());
        verify(runMapper).listStaleRunning(before, 500);
        assertThrows(IllegalArgumentException.class, () -> repository.listStaleRunningRuns(null, 10));
    }

    @Test
    void casResumeChecksOwnerStatusAndOptionalVersion() {
        when(runMapper.casResume(9L, 5L, "PAUSED_HUMAN", 3, "RUNNING", null)).thenReturn(1);
        assertTrue(repository.casResume(9L, 5L, "PAUSED_HUMAN", 3, "RUNNING", null));
        verify(runMapper).casResume(9L, 5L, "PAUSED_HUMAN", 3, "RUNNING", null);
        assertThrows(IllegalArgumentException.class,
                () -> repository.casResume(9L, null, "PAUSED_HUMAN", 3, "RUNNING", null));
        assertThrows(IllegalArgumentException.class,
                () -> repository.casResume(9L, 5L, "PAUSED_HUMAN", -1, "RUNNING", null));
    }
}
