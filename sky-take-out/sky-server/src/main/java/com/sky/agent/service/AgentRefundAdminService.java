package com.sky.agent.service;

import com.sky.agent.mapper.AgentRunMapper;
import com.sky.service.CouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AgentRefundAdminService {

    private final AgentRunMapper mapper;
    private final CouponService couponService;

    public List<Map<String, Object>> list(String status) {
        return mapper.listRefunds(status);
    }

    @Transactional
    public void approve(Long id, String operator, String remark) {
        int rows = mapper.approveRefund(id, operator, remark);
        if (rows == 0) {
            throw new IllegalStateException("退款申请不存在或已被处理");
        }
        Map<String, Object> request = mapper.listRefunds(null).stream()
                .filter(x -> String.valueOf(id).equals(String.valueOf(x.get("id"))))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("退款申请不存在"));
        Long orderId = ((Number) request.get("orderId")).longValue();
        int orderRows = mapper.markOrderRefunded(orderId);
        if (orderRows == 0) {
            throw new IllegalStateException("订单不满足退款条件（未支付或已退款）");
        }
        couponService.restoreByOrder(orderId);
    }

    public void reject(Long id, String operator, String remark) {
        int rows = mapper.rejectRefund(id, operator, remark);
        if (rows == 0) {
            throw new IllegalStateException("退款申请不存在或已被处理");
        }
    }
}
