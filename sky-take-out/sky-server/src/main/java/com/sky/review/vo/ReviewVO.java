package com.sky.review.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ReviewVO {
    private Long id;
    private Long orderId;
    private Long userId;
    private Integer star;
    private List<String> tags;
    private String content;
    private List<String> images;
    private Boolean anonymous;
    private String status;
    private String auditReason;
    private String displayName;
    private String displayAvatar;
    private String replyContent;
    private LocalDateTime replyTime;
    private Integer helpfulCount;
    private Boolean helpful;
    private LocalDateTime createdAt;
}
