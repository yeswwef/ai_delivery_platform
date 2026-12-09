package com.sky.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface CouponService {

    List<Map<String, Object>> available(Long userId, Long storeId, BigDecimal goodsAmount);

    Map<String, Object> lock(Long couponId, Long userId, Long storeId, BigDecimal goodsAmount);

    void markUsed(Long couponId, Long userId, Long orderId);

    void restoreByOrder(Long orderId);
}
