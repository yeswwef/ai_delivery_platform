package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiKnowledgeDoc {
    private Long id;
    private String title;
    private String filename;
    private String contentType;
    private String status;
    private Integer chunkCount;
    /** 商户ID，0=平台全局知识 */
    private Long merchantId;
    /** 门店ID，0=商户级/全局知识 */
    private Long storeId;
    /** 生效开始时间，NULL=立即生效 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime validFrom;
    /** 生效结束时间，NULL=长期有效 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime validTo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
