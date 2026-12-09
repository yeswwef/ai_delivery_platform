package com.sky.agent.service;

import com.sky.agent.mapper.AgentRunMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserRefundService {
    private final AgentRunMapper mapper;
    private final com.sky.service.CouponService couponService;

    @Transactional
    public Map<String, Object> apply(Long userId, Long orderId, String reason) {
        Map<String, Object> order = mapper.getOrderForUser(orderId, userId);
        if (order == null) throw new IllegalStateException("订单不存在或不属于当前用户");
        Number payStatus = (Number) order.get("payStatus");
        if (payStatus == null || payStatus.intValue() != 1) throw new IllegalStateException("只有已支付订单可以申请退款");
        Number refundStatus = (Number) order.get("refundStatus");
        if (refundStatus != null && refundStatus.intValue() == 1) throw new IllegalStateException("该订单已退款");
        if (mapper.countPendingRefund(orderId, userId) > 0) throw new IllegalStateException("已有退款申请在审核中");

        Map<String, Object> latest = mapper.latestRefund(orderId, userId);
        if (latest != null && "APPROVED".equals(latest.get("status"))) throw new IllegalStateException("该订单已退款");

        Object amountObj = order.get("amount");
        BigDecimal amount = amountObj == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(amountObj));
        mapper.insertUserRefund(orderId, userId, amount, reason == null || reason.trim().isEmpty() ? "用户申请退款" : reason.trim());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", orderId);
        result.put("status", "PENDING");
        result.put("amount", amount);
        return result;
    }

    public Map<String, Object> status(Long userId, Long orderId) {
        Map<String, Object> latest = mapper.latestRefund(orderId, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", orderId);
        result.put("apply", latest);
        return result;
    }

    /** 30 分钟未审核自动通过，只改申请和订单，不改其他业务数据。 */
    @Transactional
    public int autoApproveExpired() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(30);
        List<Long> ids = mapper.listExpiredPendingRefunds(cutoff);
        List<Long> done = new ArrayList<>();
        for (Long id : ids) {
            int rows = mapper.autoApproveRefund(id, cutoff);
            if (rows > 0) {
                Long orderId = mapper.getRefundOrderId(id);
                if (orderId != null) {
                    mapper.markOrderRefunded(orderId);
                    couponService.restoreByOrder(orderId);
                }
                done.add(id);
            }
        }
        return done.size();
    }
}
