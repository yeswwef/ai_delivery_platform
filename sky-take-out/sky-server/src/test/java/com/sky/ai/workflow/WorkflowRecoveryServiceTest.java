package com.sky.ai.workflow;

import com.sky.ai.workflow.entity.AgentWorkflowRun;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkflowRecoveryServiceTest {

    @Test
    void scanStaleRunsMarksRunningAsFailedAndUsesConfiguredTimeoutAndLimit() {
        WorkflowProperties properties = new WorkflowProperties();
        properties.setStaleTimeoutSeconds(120);
        properties.setRecoveryScanLimit(2);
        WorkflowRepository repository = mock(WorkflowRepository.class);
        AgentWorkflowRun run = AgentWorkflowRun.builder()
                .id(11L).userId(5L).currentNode("expert").status("RUNNING").build();
        when(repository.listStaleRunningRuns(any(LocalDateTime.class), eq(2))).thenReturn(List.of(run));
        when(repository.casStatus(eq(11L), eq("RUNNING"), eq("FAILED"),
                contains("checkpoint"))).thenReturn(true);

        WorkflowRecoveryService service = new WorkflowRecoveryService(repository, properties);
        LocalDateTime latestAcceptable = LocalDateTime.now().minusSeconds(119);
        int recovered = service.scanStaleRuns();

        assertEquals(1, recovered);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).listStaleRunningRuns(cutoffCaptor.capture(), eq(2));
        assertFalse(cutoffCaptor.getValue().isAfter(latestAcceptable));
        verify(repository).casStatus(eq(11L), eq("RUNNING"), eq("FAILED"), contains("checkpoint"));
    }

    @Test
    void scanStaleRunsReturnsZeroWhenDisabled() {
        WorkflowProperties properties = new WorkflowProperties();
        properties.setRecoveryScanEnabled(false);
        WorkflowRepository repository = mock(WorkflowRepository.class);

        WorkflowRecoveryService service = new WorkflowRecoveryService(repository, properties);

        assertEquals(0, service.scanStaleRuns());
        verifyNoInteractions(repository);
    }

    @Test
    void scanStaleRunsOnlyCountsSuccessfulCas() {
        WorkflowProperties properties = new WorkflowProperties();
        WorkflowRepository repository = mock(WorkflowRepository.class);
        AgentWorkflowRun first = AgentWorkflowRun.builder().id(21L).userId(5L).build();
        AgentWorkflowRun second = AgentWorkflowRun.builder().id(22L).userId(5L).build();
        when(repository.listStaleRunningRuns(any(LocalDateTime.class), eq(100)))
                .thenReturn(List.of(first, second));
        when(repository.casStatus(eq(21L), eq("RUNNING"), eq("FAILED"), anyString())).thenReturn(true);
        when(repository.casStatus(eq(22L), eq("RUNNING"), eq("FAILED"), anyString())).thenReturn(false);

        WorkflowRecoveryService service = new WorkflowRecoveryService(repository, properties);

        assertEquals(1, service.scanStaleRuns());
        verify(repository).casStatus(eq(21L), eq("RUNNING"), eq("FAILED"), anyString());
        verify(repository).casStatus(eq(22L), eq("RUNNING"), eq("FAILED"), anyString());
    }

    @Test
    void scanOnStartupSwallowsRepositoryFailure() {
        WorkflowProperties properties = new WorkflowProperties();
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.listStaleRunningRuns(any(LocalDateTime.class), eq(100)))
                .thenThrow(new IllegalStateException("db unavailable"));
        WorkflowRecoveryService service = new WorkflowRecoveryService(repository, properties);

        service.scanOnStartup();

        verify(repository).listStaleRunningRuns(any(LocalDateTime.class), eq(100));
        verify(repository, never()).casStatus(any(), anyString(), anyString(), anyString());
    }
}
