package com.sky.agent.service;

import com.sky.agent.mapper.AgentRunMapper;
import com.sky.context.BaseContext;
import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.rider.service.RiderTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
public class UserRefundService {
    private final AgentRunMapper mapper;
    private final com.sky.service.CouponService couponService;
    private final OrderMapper orderMapper;
    private final RiderTaskService riderTaskService;

    /**
     * 用户申请退款：只允许 已接单(3)/配送中(4) 且已支付，必须填写原因。
     * 待接单(2) 由“取消订单”走直接退款，不进入审核队列。
     */
    @Transactional
    public Map<String, Object> apply(Long userId, Long orderId, String reason) {
        Orders order = orderMapper.getByIdForUpdate(orderId);
        if (order == null || userId == null || (order.getUserId() != null && !order.getUserId().equals(userId))) {
            throw new IllegalStateException("订单不存在或不属于当前用户");
        }
        if (order.getPayStatus() == null || order.getPayStatus() != Orders.PAID) {
            throw new IllegalStateException("只有已支付订单可以申请退款");
        }
        if (order.getRefundStatus() != null && order.getRefundStatus() == 1) {
            throw new IllegalStateException("该订单已退款");
        }
        if (order.getStatus() != null && order.getStatus() == Orders.PENDING_PAYMENT) {
            throw new IllegalStateException("订单未支付，可直接取消");
        }
        if (order.getStatus() != null && order.getStatus() == Orders.TO_BE_CONFIRMED) {
            throw new IllegalStateException("商家尚未接单，可直接取消订单并全额退款");
        }
        if (order.getStatus() != null && order.getStatus() == Orders.COMPLETED) {
            throw new IllegalStateException("订单已送达，不能申请退款");
        }
        if (order.getStatus() != null && order.getStatus() == Orders.CANCELLED) {
            throw new IllegalStateException("订单已取消");
        }
        if (order.getStatus() == null || (order.getStatus() != Orders.CONFIRMED
                && order.getStatus() != Orders.DELIVERY_IN_PROGRESS)) {
            throw new IllegalStateException("当前订单状态不可申请退款");
        }
        if (mapper.countPendingRefundByOrder(orderId) > 0) {
            throw new IllegalStateException("已有退款申请在审核中");
        }
        Map<String, Object> latest = mapper.latestRefund(orderId, userId);
        if (latest != null && "APPROVED".equals(String.valueOf(latest.get("status")))) {
            throw new IllegalStateException("该订单已退款");
        }
        String safeReason = reason == null ? "" : reason.trim();
        if (safeReason.isEmpty()) {
            throw new IllegalStateException("请填写退款原因");
        }
        if (safeReason.length() > 200) {
            safeReason = safeReason.substring(0, 200);
        }
        BigDecimal amount = order.getAmount() == null ? BigDecimal.ZERO : order.getAmount();
        mapper.insertUserRefund(orderId, order.getUserId(), order.getStoreId(), amount, safeReason);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", orderId);
        result.put("status", "PENDING");
        result.put("amount", amount);
        result.put("reason", safeReason);
        return result;
    }

    public Map<String, Object> status(Long userId, Long orderId) {
        Map<String, Object> latest = mapper.latestRefund(orderId, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", orderId);
        result.put("apply", latest);
        return result;
    }

    /** 商家/平台退款列表：店长只看本店，平台管理员/商户主账号看全部。 */
    public List<Map<String, Object>> listForMerchant(String status) {
        Long scopeStoreId = resolveScopeStoreId();
        String st = status == null || status.trim().isEmpty() ? null : status.trim();
        return mapper.listRefunds(st, scopeStoreId);
    }

    /** 商家/平台同意退款，返回 null 表示成功，否则返回业务提示。 */
    @Transactional
    public String approve(Long id, String operator, String remark) {
        return processApprove(id, operator, remark, resolveScopeStoreId());
    }

    /** 商家/平台驳回退款，必须填写原因。 */
    @Transactional
    public String reject(Long id, String operator, String remark) {
        Map<String, Object> req = mapper.getRefundById(id);
        if (req == null) {
            return "退款申请不存在";
        }
        if (!"PENDING".equals(String.valueOf(req.get("status")))) {
            return "退款申请已处理";
        }
        checkStoreScope(req);
        String safeRemark = remark == null ? "" : remark.trim();
        if (safeRemark.isEmpty()) {
            throw new IllegalStateException("请填写驳回原因");
        }
        if (safeRemark.length() > 200) {
            safeRemark = safeRemark.substring(0, 200);
        }
        int rows = mapper.rejectRefund(id, operator, safeRemark);
        return rows > 0 ? null : "退款申请已被处理";
    }

    /**
     * 超时自动审核：只针对未取餐的订单（订单 2/3 且任务未到 DELIVERING），10 分钟未处理自动同意。
     */
    public int autoApproveExpired() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(10);
        List<Long> ids = mapper.listExpiredPendingRefunds(cutoff);
        List<Long> done = new ArrayList<>();
        for (Long id : ids) {
            try {
                String error = processApprove(id, "SYSTEM", "超时10分钟未审核，自动通过", null);
                if (error == null) {
                    done.add(id);
                }
            } catch (Exception e) {
                log.warn("自动退款失败 refundId={} err={}", id, e.getMessage());
            }
        }
        return done.size();
    }

    private String processApprove(Long id, String operator, String remark, Long scopeStoreId) {
        Map<String, Object> req = mapper.getRefundById(id);
        if (req == null) {
            return "退款申请不存在";
        }
        if (!"PENDING".equals(String.valueOf(req.get("status")))) {
            return "退款申请已处理";
        }
        Long requestStoreId = toLong(req.get("storeId"));
        if (scopeStoreId != null && !scopeStoreId.equals(requestStoreId)) {
            throw new IllegalStateException("无权处理其他门店的退款");
        }
        Long orderId = toLong(req.get("orderId"));
        String safeRemark = remark == null || remark.trim().isEmpty() ? "商家审核通过" : remark.trim();
        if (safeRemark.length() > 200) {
            safeRemark = safeRemark.substring(0, 200);
        }
        Orders order = orderMapper.getById(orderId);
        if (order == null) {
            mapper.rejectRefund(id, operator, "订单不存在，退款申请失效");
            return "订单不存在，退款申请失效";
        }
        if (order.getPayStatus() == null || order.getPayStatus() != Orders.PAID
                || (order.getRefundStatus() != null && order.getRefundStatus() == 1)) {
            mapper.rejectRefund(id, operator, "订单未支付或已退款，申请失效");
            return "订单未支付或已退款，申请失效";
        }
        if (order.getStatus() != null && order.getStatus() == Orders.COMPLETED) {
            mapper.rejectRefund(id, operator, "订单已送达，退款申请失效");
            return "订单已送达，退款申请失效";
        }
        if (order.getStatus() == null || order.getStatus() < Orders.TO_BE_CONFIRMED
                || order.getStatus() > Orders.DELIVERY_IN_PROGRESS) {
            mapper.rejectRefund(id, operator, "订单状态已变更，退款申请失效");
            return "订单状态已变更，退款申请失效";
        }
        String cancelReason = "退款通过：" + req.get("reason");
        if (cancelReason.length() > 200) {
            cancelReason = cancelReason.substring(0, 200);
        }
        int taskResult = riderTaskService.cancelByOrder(orderId, cancelReason);
        if (taskResult < 0) {
            mapper.rejectRefund(id, operator, "骑手已送达，退款申请失效");
            return "骑手已送达，退款申请失效";
        }
        int orderRows = orderMapper.cancelPaidWithRefund(orderId, cancelReason);
        if (orderRows != 1) {
            // 抛出异常让事务回滚已取消的任务及可能产生的骑手补偿
            throw new IllegalStateException("订单状态已变化，无法退款");
        }
        int rows = mapper.approveRefund(id, operator, safeRemark);
        if (rows == 0) {
            throw new IllegalStateException("退款申请已被处理");
        }
        couponService.restoreByOrder(orderId);
        mapper.rejectPendingRefundsByOrder(orderId, operator, "订单已退款，其他退款申请自动失效");
        return null;
    }

    private void checkStoreScope(Map<String, Object> req) {
        Long scopeStoreId = resolveScopeStoreId();
        if (scopeStoreId != null) {
            Long requestStoreId = toLong(req.get("storeId"));
            if (!scopeStoreId.equals(requestStoreId)) {
                throw new IllegalStateException("无权处理其他门店的退款");
            }
        }
    }

    private Long resolveScopeStoreId() {
        String role = BaseContext.getRole();
        if ("PLATFORM_ADMIN".equals(role) || "MERCHANT_OWNER".equals(role)) {
            return null;
        }
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("当前账号缺少门店上下文，无法处理退款");
        }
        return storeId;
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return Long.valueOf(String.valueOf(value));
    }
}
