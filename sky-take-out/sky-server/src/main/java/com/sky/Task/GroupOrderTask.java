package com.sky.Task;

import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.service.GroupService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 团购订单超时关单：只处理“待支付”的团购订单，取消并回补 DB/Redis 库存。
 */
@Component
@Slf4j
public class GroupOrderTask {

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private GroupService groupService;

    @Scheduled(cron = "0 * * * * ?")
    public void cancelTimeoutGroupOrders() {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(15);
        List<Orders> orders = orderMapper.listTimeoutGroupOrders(deadline);
        if (orders == null || orders.isEmpty()) {
            return;
        }
        int success = 0;
        for (Orders order : orders) {
            try {
                if (groupService.cancelTimeoutOrder(order.getNumber()) != null) {
                    success++;
                }
            } catch (Exception e) {
                log.warn("group order timeout cancel failed, number={}, msg={}",
                        order.getNumber(), e.getMessage());
            }
        }
        log.info("group order timeout scan: candidates={}, cancelled={}", orders.size(), success);
    }
}
