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
public class ReviewHelpful {
    private Long id;
    private Long reviewId;
    private Long userId;
    private LocalDateTime createdAt;
}
