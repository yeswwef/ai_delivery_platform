package com.sky.review.entity;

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
public class ReviewSummary {
    private Long id;
    private String targetType;
    private Long targetId;
    private String summary;
    private String positiveJson;
    private String negativeJson;
    private String quoteReviewIdsJson;
    private Integer reviewCount;
    private BigDecimal avgStar;
    private Integer version;
    private LocalDateTime updatedAt;
}
