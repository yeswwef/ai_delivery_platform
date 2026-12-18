package com.sky.service.impl;

import com.sky.exception.OrderBusinessException;
import com.sky.mapper.CouponMapper;
import com.sky.service.CouponService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class CouponServiceImpl implements CouponService {

    @Autowired
    private CouponMapper couponMapper;

    @Override
    public List<Map<String, Object>> available(Long userId, Long storeId, BigDecimal goodsAmount) {
        List<Map<String, Object>> list = couponMapper.listAvailable(userId, storeId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> item : list) {
            Map<String, Object> row = new HashMap<>(item);
            BigDecimal min = decimal(item.get("minAmount"));
            boolean usable = goodsAmount != null && goodsAmount.compareTo(min) >= 0;
            row.put("usable", usable);
            row.put("reason", usable ? "" : "还差 ¥" + min.subtract(goodsAmount).max(BigDecimal.ZERO));
            result.add(row);
        }
        return result;
    }

    @Override
    public Map<String, Object> lock(Long couponId, Long userId, Long storeId, BigDecimal goodsAmount) {
        Map<String, Object> coupon = couponMapper.getById(couponId, userId);
        if (coupon == null) {
            throw new OrderBusinessException("优惠券不存在");
        }
        if (!"UNUSED".equals(String.valueOf(coupon.get("status")))) {
            throw new OrderBusinessException("优惠券已使用或已失效");
        }
        String scope = String.valueOf(coupon.get("scope"));
        boolean platform = "ALL".equalsIgnoreCase(scope) || "PLATFORM".equalsIgnoreCase(scope);
        Object couponStore = coupon.get("storeId");
        if (!platform && couponStore != null
                && (storeId == null || ((Number) couponStore).longValue() != storeId.longValue())) {
            throw new OrderBusinessException("该优惠券不适用于当前门店");
        }
        Object expire = coupon.get("expireTime");
        if (expire instanceof LocalDateTime && ((LocalDateTime) expire).isBefore(LocalDateTime.now())) {
            throw new OrderBusinessException("优惠券已过期");
        }
        BigDecimal min = decimal(coupon.get("minAmount"));
        if (goodsAmount == null || goodsAmount.compareTo(min) < 0) {
            throw new OrderBusinessException("未达到优惠券使用门槛");
        }
        if (couponMapper.lock(couponId, userId) == 0) {
            throw new OrderBusinessException("优惠券已被占用，请重新选择");
        }
        return coupon;
    }

    @Override
    public void markUsed(Long couponId, Long userId, Long orderId) {
        if (couponId != null && couponMapper.markUsed(couponId, userId, orderId) == 0) {
            throw new OrderBusinessException("优惠券状态异常，请重试");
        }
    }

    @Override
    public void restoreByOrder(Long orderId) {
        if (orderId != null) {
            couponMapper.restoreByOrder(orderId);
        }
    }

    private BigDecimal decimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(String.valueOf(value));
    }
}
