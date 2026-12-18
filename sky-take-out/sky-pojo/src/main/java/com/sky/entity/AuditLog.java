package com.sky.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class AuditLog implements Serializable {
    private Long id;
    private Long employeeId;
    private Long merchantId;
    private Long storeId;
    private String action;
    private String resource;
    private String resourceId;
    private String result;
    private String ip;
    private String userAgent;
    private String traceId;
    private String detailJson;
    private LocalDateTime createdAt;
    private String operatorName;
    private String storeName;
}
