package com.sky.agent.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentCollabRun {
    private Long id;
    private Long userId;
    private String message;
    private String planJson;
    private String traceJson;
    private String result;
    private String status;
    private LocalDateTime createdAt;
}
