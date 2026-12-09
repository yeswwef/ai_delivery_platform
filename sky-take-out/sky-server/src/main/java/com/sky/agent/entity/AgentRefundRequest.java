package com.sky.agent.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentRefundRequest {
    private Long id;
    private Long runId;
    private Long orderId;
    private Long userId;
    private BigDecimal amount;
    private String reason;
    private String status;
    private LocalDateTime createdAt;
    private String approvedBy;
    private LocalDateTime approvedAt;
    private String remark;
}
