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
public class AiMessage {
    private Long id;
    private Long conversationId;
    private String role;
    private Long senderId;
    private String content;
    private String sourcesJson;
    private String metaJson;
    private LocalDateTime createdAt;
}
