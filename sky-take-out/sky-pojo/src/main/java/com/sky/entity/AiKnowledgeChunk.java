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
public class AiKnowledgeChunk {
    private Long id;
    /** 门店ID，0=全局知识 */
    private Long storeId;
    private Long docId;
    private String title;
    private String content;
    private String keywords;
    private LocalDateTime createdAt;
    private String embedding;
    private String embeddingModel;
    private String contentHash;
    private LocalDateTime embeddedAt;
}
