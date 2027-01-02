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
public class AgentWorkflowRun {
    private Long id;
    private Long userId;
    private Long storeId;
    private String conversationId;
    private Long agentCollabRunId;
    private String message;
    private String status;
    private String currentNode;
    private Integer iterations;
    private String planJson;
    private String stateJson;
    private String result;
    private String traceId;
    private String error;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
