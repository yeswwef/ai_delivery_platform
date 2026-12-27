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
public class AiConversation {
    private Long id;
    private Long userId;
    private Long storeId;
    private String mode;
    private Long handoffTicketId;
    private LocalDateTime lastMessageAt;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
