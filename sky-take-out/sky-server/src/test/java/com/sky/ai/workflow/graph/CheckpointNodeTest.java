package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.sky.ai.workflow.WorkflowProperties;
import com.sky.ai.workflow.WorkflowRepository;
import com.sky.ai.workflow.WorkflowState;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CheckpointNodeTest {

    private OverAllState stateWithRunId(Long workflowRunId, int iterations) {
        OverAllState state = mock(OverAllState.class);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", 5L);
        data.put("storeId", 1L);
        data.put("message", "查订单");
        data.put("workflowRunId", workflowRunId);
        data.put("traceId", "wf-test");
        data.put("iterations", iterations);
        when(state.data()).thenReturn(data);
        when(state.value("workflowRunId")).thenReturn(Optional.ofNullable(workflowRunId));
        when(state.value("iterations")).thenReturn(Optional.of(iterations));
        return state;
    }

    @Test
    void savesCheckpointAndNodeRunAfterNodeSuccess() throws Exception {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.startNodeRun(100L, "plan", 1)).thenReturn(55L);
        OverAllState state = stateWithRunId(100L, 0);
        NodeAction delegate = s -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("plan", "ROLE: ORDER");
            out.put("roles", List.of("ORDER"));
            out.put("iterations", 1);
            return out;
        };
        CheckpointNode node = new CheckpointNode("plan", repository, delegate);

        Map<String, Object> out = node.apply(state);

        assertEquals("ROLE: ORDER", out.get("plan"));
        ArgumentCaptor<WorkflowState> captor = ArgumentCaptor.forClass(WorkflowState.class);
        verify(repository).saveCheckpoint(eq(100L), eq("plan"), captor.capture());
        WorkflowState snapshot = captor.getValue();
        assertEquals(5L, snapshot.getUserId());
        assertEquals(1L, snapshot.getStoreId());
        assertEquals("查订单", snapshot.getMessage());
        assertEquals("100", snapshot.getRunId());
        assertEquals("wf-test", snapshot.getTraceId());
        assertEquals("ROLE: ORDER", snapshot.getPlan());
        assertEquals("RUNNING", snapshot.getStatus());
        assertEquals(1, snapshot.getMetadata().get("iterations"));
        assertEquals(List.of("ORDER"), snapshot.getMetadata().get("roles"));
        verify(repository).finishNodeRun(eq(55L), eq("SUCCESS"), anyLong(), isNull());
    }

    @Test
    void marksNodeRunFailedAndDoesNotSaveCheckpointWhenNodeThrows() {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.startNodeRun(100L, "expert", 1)).thenReturn(56L);
        OverAllState state = stateWithRunId(100L, 1);
        NodeAction delegate = s -> {
            throw new IllegalStateException("模拟专家失败");
        };
        CheckpointNode node = new CheckpointNode("expert", repository, delegate);

        assertThrows(IllegalStateException.class, () -> node.apply(state));

        verify(repository).finishNodeRun(eq(56L), eq("FAILED"), anyLong(), contains("模拟专家失败"));
        verify(repository, never()).saveCheckpoint(anyLong(), anyString(), any());
    }

    @Test
    void abortsAndMarksNodeFailedWhenCheckpointSaveFailsByDefault() throws Exception {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.startNodeRun(100L, "plan", 1)).thenReturn(57L);
        when(repository.saveCheckpoint(eq(100L), eq("plan"), any()))
                .thenThrow(new IllegalStateException("checkpoint db down"));
        OverAllState state = stateWithRunId(100L, 0);
        NodeAction delegate = s -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("plan", "ROLE: ORDER");
            out.put("iterations", 1);
            return out;
        };
        CheckpointNode node = new CheckpointNode("plan", repository, delegate);

        assertThrows(IllegalStateException.class, () -> node.apply(state));

        verify(repository).finishNodeRun(eq(57L), eq("FAILED"), anyLong(),
                contains("checkpoint保存失败"));
    }

    @Test
    void continuesWhenContinueOnCheckpointFailIsEnabled() throws Exception {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.startNodeRun(100L, "plan", 1)).thenReturn(58L);
        when(repository.saveCheckpoint(eq(100L), eq("plan"), any()))
                .thenThrow(new IllegalStateException("checkpoint db down"));
        WorkflowProperties properties = new WorkflowProperties();
        properties.setContinueOnCheckpointFail(true);
        OverAllState state = stateWithRunId(100L, 0);
        NodeAction delegate = s -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("plan", "ROLE: ORDER");
            out.put("iterations", 1);
            return out;
        };
        CheckpointNode node = new CheckpointNode("plan", repository, delegate, properties);

        Map<String, Object> out = node.apply(state);

        assertEquals("ROLE: ORDER", out.get("plan"));
        verify(repository).finishNodeRun(eq(58L), eq("SUCCESS"), anyLong(),
                contains("checkpoint保存失败"));
    }

    @Test
    void skipsPersistenceWhenWorkflowRunIdMissing() throws Exception {
        WorkflowRepository repository = mock(WorkflowRepository.class);
        OverAllState state = stateWithRunId(null, 0);
        NodeAction delegate = s -> Map.of("plan", "ORDER");
        CheckpointNode node = new CheckpointNode("plan", repository, delegate);

        Map<String, Object> out = node.apply(state);

        assertEquals("ORDER", out.get("plan"));
        verifyNoInteractions(repository);
        verify(repository, never()).startNodeRun(anyLong(), anyString(), anyInt());
    }
}
