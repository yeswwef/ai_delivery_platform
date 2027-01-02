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
public class AgentWorkflowHumanTask {
    private Long id;
    private Long runId;
    private Long userId;
    private Long storeId;
    private String nodeName;
    private String reason;
    private String status;
    private String requestJson;
    private String responseJson;
    private Long approverId;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime finishedAt;
}
