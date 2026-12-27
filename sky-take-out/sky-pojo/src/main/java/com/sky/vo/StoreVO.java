package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 用户端门店列表项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StoreVO implements Serializable {

    private Long id;
    private String name;
    private String address;
    private String district;
    private String phone;
    private String description;
    private String storeType;
    /** 所属商户名称，平台多商家展示用 */
    private String merchantName;
    private BigDecimal lng;
    private BigDecimal lat;
    /** 距用户直线距离，米；未授权定位时为空 */
    private Integer distanceM;
    /** 是否在配送范围内 */
    private Boolean deliveryAvailable;
    private Integer deliveryRadiusM;
    private BigDecimal deliveryFee;
    private BigDecimal minDeliveryAmount;
    private Integer businessStatus;
    private String openTime;
    private String closeTime;
    private Integer status;
}
