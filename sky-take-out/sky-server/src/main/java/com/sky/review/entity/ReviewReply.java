package com.sky.review.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewReply {
    private Long id;
    private Long reviewId;
    private Long merchantId;
    private String content;
    private LocalDateTime createdAt;
}
