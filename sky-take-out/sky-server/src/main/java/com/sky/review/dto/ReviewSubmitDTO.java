package com.sky.review.dto;

import lombok.Data;

import java.util.List;

@Data
public class ReviewSubmitDTO {
    private Long orderId;
    private Integer star;
    private List<String> tags;
    private String content;
    private List<String> images;
    private Boolean anonymous;
}
