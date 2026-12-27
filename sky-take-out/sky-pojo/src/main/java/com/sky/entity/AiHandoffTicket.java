package com.sky.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiHandoffTicket {
    private Long id;
    private Long conversationId;
    private Long userId;
    private Long storeId;
    private String status;
    private String triggerType;
    private String triggerReason;
    private Long agentId;
    private LocalDateTime assignedAt;
    private LocalDateTime closedAt;
    private Long closedBy;
    private String closeReason;
    private LocalDateTime lastUserMessageAt;
    private LocalDateTime lastAgentMessageAt;
    private String awaitingRole;
    private LocalDateTime awaitingSince;
    private LocalDateTime agentRemindedAt;
    private LocalDateTime userRemindedAt;
    private String rating;
    private String ratingComment;
    private LocalDateTime ratedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
