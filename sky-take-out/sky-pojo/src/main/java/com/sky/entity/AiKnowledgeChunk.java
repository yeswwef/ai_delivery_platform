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
    /** 门店ID，0=商户级/全局知识 */
    private Long storeId;
    /** 商户ID，0=平台全局知识 */
    private Long merchantId;
    private Long docId;
    private String title;
    private String content;
    private String keywords;
    private LocalDateTime createdAt;
    private String embedding;
    private String embeddingModel;
    private String contentHash;
    private LocalDateTime embeddedAt;
    /** 生效开始时间，NULL=立即生效 */
    private LocalDateTime validFrom;
    /** 生效结束时间，NULL=长期有效 */
    private LocalDateTime validTo;
}
