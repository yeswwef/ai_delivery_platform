package com.sky.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

@Data
public class CouponTemplateDTO implements Serializable {
    private Long id;
    private Long storeId;
    private String scope;
    private String name;
    private BigDecimal amount;
    private BigDecimal minAmount;
    private Integer dailyLimit;
    private Integer validDays;
    private Integer status;
}
