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
public class AgentWorkflowCheckpoint {
    private Long id;
    private Long runId;
    private String nodeName;
    private String stateJson;
    private Integer version;
    private LocalDateTime createdAt;
}
