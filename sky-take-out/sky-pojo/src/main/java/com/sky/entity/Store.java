package com.sky.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 门店。坐标统一使用 GCJ-02（高德坐标系）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Store implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long merchantId;

    private String name;

    private String code;

    private String phone;

    private String province;

    private String city;

    private String district;

    private String address;

    /** 门店简介 */
    private String description;

    /** 门店业态（如 咖啡饮品/奶茶饮品/水果生鲜/便利店/西式快餐/轻食沙拉） */
    private String storeType;

    /** GCJ-02 经度 */
    private BigDecimal lng;

    /** GCJ-02 纬度 */
    private BigDecimal lat;

    /** 配送半径，米 */
    private Integer deliveryRadiusM;

    private BigDecimal minDeliveryAmount;

    private BigDecimal deliveryFee;

    private BigDecimal packingFee;

    /** 1营业 0休息 */
    private Integer businessStatus;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime openTime;

    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime closeTime;

    /** 1启用 0停用 */
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
