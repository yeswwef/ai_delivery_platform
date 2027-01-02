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

    /** Router 判定的执行路线：DIRECT/RAG/TOOL/WORKFLOW/CLARIFY/HANDOFF */
    private String route;
    private Double routeConfidence;
    private String handler;
    private String routeReason;

    /** Step 5/7：AnswerVerifier 是否通过；1=通过，0=拦截 */
    private Integer verified;
    /** Step 7：拦截原因，多个用分号分隔 */
    private String verifyIssues;

    /** Step 7 影子：候选 Route、候选领域、与当前执行的差异。 */
    private String shadowRoute;
    private String shadowDomains;
    private String shadowDiff;

    private LocalDateTime createdAt;
}
