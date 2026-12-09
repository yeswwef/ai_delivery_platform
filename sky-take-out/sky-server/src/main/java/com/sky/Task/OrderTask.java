package com.sky.Task;

import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
public class OrderTask {
@Autowired
private OrderMapper orderMapper;

    //@Scheduled(cron = "0 * * * * ?")
    public void proceedOrderTime(){

        log.info("订单处理超时 {}",LocalDateTime.now());
        LocalDateTime time=LocalDateTime.now().plusMinutes(-15);
        List<Orders> ordersList=orderMapper.timeOver(Orders.PENDING_PAYMENT, time);

        if (ordersList!=null && ordersList.size()>0){
            for(Orders orders:ordersList){
                orders.setStatus(Orders.CANCELLED);
                orders.setCancelTime(LocalDateTime.now());
                orders.setCancelReason("订单超时，退单");
                orderMapper.update(orders);
            }
        }
    }

    @Scheduled(cron = "0 0 1 * * ?")
    public void proceedOrderDeliver(){

        log.info("订单处理超时 {}",LocalDateTime.now());
        LocalDateTime time=LocalDateTime.now().plusMinutes(-60);
        List<Orders> ordersList=orderMapper.timeOver(Orders.DELIVERY_IN_PROGRESS, time);

        if (ordersList!=null && ordersList.size()>0){
            for(Orders orders:ordersList){
                orders.setStatus(Orders.COMPLETED);
                orders.setCancelTime(LocalDateTime.now());
                orders.setCancelReason("订单超时，退单");
                orderMapper.update(orders);
            }
        }
    }

}
