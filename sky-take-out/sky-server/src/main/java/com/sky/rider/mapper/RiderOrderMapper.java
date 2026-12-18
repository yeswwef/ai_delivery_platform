package com.sky.rider.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 骑手任务对 orders 状态的条件更新（CAS），与商家/用户侧订单接口共享同一状态机。
 */
@Mapper
public interface RiderOrderMapper {

    @Update("update orders set status=4 where id=#{orderId} and status=3")
    int markDelivering(@Param("orderId") Long orderId);

    @Update("update orders set status=5, delivery_time=#{deliveryTime} where id=#{orderId} and status=4")
    int markCompleted(@Param("orderId") Long orderId, @Param("deliveryTime") LocalDateTime deliveryTime);
}
