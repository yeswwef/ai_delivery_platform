package com.sky.rider.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 配送任务
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeliveryTask implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 商家已接单，等待商家主动呼叫骑手（仅内部状态，不展示给骑手） */
    public static final String WAIT_CALL = "WAIT_CALL";
    public static final String PENDING = "PENDING";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String ARRIVED_STORE = "ARRIVED_STORE";
    public static final String DELIVERING = "DELIVERING";
    public static final String DELIVERED = "DELIVERED";
    public static final String CANCELLED = "CANCELLED";

    private Long id;
    private Long orderId;
    private String orderNumber;
    private Long storeId;
    private Long riderId;
    private String pickupAddr;
    private BigDecimal pickupLat;
    private BigDecimal pickupLng;
    private String dropAddr;
    private BigDecimal dropLat;
    private BigDecimal dropLng;
    private String customerName;
    private String customerPhone;
    private String remark;
    private String itemsSummary;
    private Integer distanceM;
    private Integer etaMinutes;
    private BigDecimal deliveryFee;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime calledAt;
    private String status;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime acceptedAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime arrivedAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime pickedUpAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime deliveredAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime cancelledAt;
    private String cancelReason;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;
}
