package com.sky.rider.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 骑手端配置。
 */
@Component
@ConfigurationProperties(prefix = "sky.rider")
@Data
public class RiderProperties {

    private String jwtSecretKey = "itcast";
    private long ttl = 172800000L;
    private String tokenName = "rider-token";

    /** 基础配送费 */
    private BigDecimal baseFee = new BigDecimal("3.00");
    /** 每公里补贴 */
    private BigDecimal perKmFee = new BigDecimal("1.00");
    /** 每单距离补贴上限 */
    private BigDecimal maxDistanceFee = new BigDecimal("10.00");
    /** 平均骑行速度 km/h */
    private BigDecimal avgSpeedKmh = new BigDecimal("18");
    /** 取餐准备时间分钟 */
    private int prepWaitMinutes = 5;
    /** ETA 缓冲分钟 */
    private int etaBufferMinutes = 2;
    /** 额外奖励（默认 0） */
    private BigDecimal bonus = BigDecimal.ZERO;

    private String geoKeyPrefix = "rider:geo:";
}
