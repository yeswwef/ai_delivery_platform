package com.sky.ai.workflow.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentWorkflowNodeRun {
    private Long id;
    private Long runId;
    private String nodeName;
    private Integer attempt;
    private String status;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer durationMs;
    private String error;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
