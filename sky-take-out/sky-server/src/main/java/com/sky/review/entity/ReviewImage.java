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
public class ReviewImage {
    private Long id;
    private Long reviewId;
    private String url;
    private Integer sort;
    private LocalDateTime createdAt;
}
