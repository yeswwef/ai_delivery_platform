package com.sky.service;

import com.sky.context.BaseContext;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.entity.Orders;
import com.sky.exception.OrderBusinessException;
import com.sky.mapper.IdempotencyMapper;
import com.sky.mapper.OrderMapper;
import com.sky.vo.OrderSubmitVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * 请求级幂等：订单提交支持 Idempotency-Key。
 * 同一用户、同一 key 的重复请求只会创建一个订单；并发请求等待首个请求完成后返回同一订单。
 */
@Service
public class IdempotencyService {

    private static final String BIZ_ORDER_SUBMIT = "ORDER_SUBMIT";

    @Autowired
    private IdempotencyMapper idempotencyMapper;
    @Autowired
    private OrderService orderService;
    @Autowired
    private OrderMapper orderMapper;

    public OrderSubmitVO submitOrder(OrdersSubmitDTO dto, String rawKey) {
        Long userId = BaseContext.getCurrentId();
        if (userId == null) {
            throw new OrderBusinessException("请先登录");
        }
        String idemKey = sha256(userId + ":order:submit:" + rawKey);
        Map<String, Object> existing = idempotencyMapper.find(idemKey);
        if (existing == null) {
            try {
                idempotencyMapper.insert(idemKey, BIZ_ORDER_SUBMIT);
                try {
                    OrderSubmitVO vo = orderService.submit(dto);
                    idempotencyMapper.complete(idemKey, vo.getId());
                    return vo;
                } catch (RuntimeException e) {
                    idempotencyMapper.remove(idemKey);
                    throw e;
                }
            } catch (DuplicateKeyException e) {
                existing = idempotencyMapper.find(idemKey);
            }
        }
        if (existing != null) {
            Object bizId = existing.get("bizId");
            if (bizId == null) {
                for (int i = 0; i < 15; i++) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    Map<String, Object> rec = idempotencyMapper.find(idemKey);
                    if (rec != null && rec.get("bizId") != null) {
                        bizId = rec.get("bizId");
                        break;
                    }
                }
            }
            if (bizId != null) {
                Orders order = orderMapper.getById(((Number) bizId).longValue());
                if (order != null) {
                    return OrderSubmitVO.builder()
                            .id(order.getId())
                            .orderNumber(order.getNumber())
                            .orderAmount(order.getAmount())
                            .orderTime(order.getOrderTime())
                            .build();
                }
            }
            throw new OrderBusinessException("订单正在处理中，请稍后重试");
        }
        throw new OrderBusinessException("订单提交失败，请重试");
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
