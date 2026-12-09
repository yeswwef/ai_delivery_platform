package com.sky.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 一次对话运行记录，用于 Ops 观测和评测。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiRun implements Serializable {

    private Long id;
    private Long conversationId;
    private Long messageId;
    private Long userId;
    private String intent;
    private String toolName;
    private String mode;
    private String model;
    private Integer ragUsed;
    private Integer toolCount;
    private Integer latencyMs;
    private Integer firstTokenMs;
    private Integer promptTokens;
    private Integer completionTokens;
    private String status;
    private String errorMessage;
    private LocalDateTime createdAt;
}
