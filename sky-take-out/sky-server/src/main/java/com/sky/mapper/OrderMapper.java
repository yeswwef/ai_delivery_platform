package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderMapper {
    void insert(Orders orders);

    void insertBatch(List<OrderDetail> orderDetailList);

    @Select("select * from orders where number = #{orderNumber}")
    Orders getByNumber(String orderNumber);


    void update(Orders orders);

    Page<Orders> pageQuery(OrdersPageQueryDTO ordersPageQueryDTO);

    @Select("select * from orders where id=#{id}")
    Orders getById(Long id);


    @Select("select count(*) from orders where store_id=#{storeId} and status=#{status}")
    Integer countStatus(@Param("storeId") Long storeId, @Param("status") Integer status);

    @Update("update orders set status=6,pay_status=2,refund_status=1,refund_time=now(),cancel_time=now()," +
            "cancel_reason=#{reason} where id=#{id} and user_id=#{userId} and status=2 and pay_status=1")
    int userCancelAndRefund(@Param("id") Long id, @Param("userId") Long userId, @Param("reason") String reason);

    @Select("select * from orders where status=#{status} and order_time<#{orderTime}")
    List<Orders> timeOver(Integer status, LocalDateTime orderTime);

    /**
     * 幂等取消待支付团购订单：只有 status=1、pay_status=0、biz_type=2 时才会更新。
     */
    @Update("update orders set status = 6, cancel_reason = #{reason}, cancel_time = now() " +
            "where id = #{id} and status = 1 and pay_status = 0 and biz_type = 2")
    int cancelPendingGroupOrder(@Param("id") Long id, @Param("reason") String reason);

    @Select("select * from orders where biz_type = 2 and status = 1 and pay_status = 0 " +
            "and order_time < #{time} order by order_time asc limit 100")
    List<Orders> listTimeoutGroupOrders(@Param("time") LocalDateTime time);

    /**
     * 支付团购订单：只允许从“待支付 + 未支付”迁移，避免和取消/超时任务并发时重复支付。
     */
    @Update("update orders set status = #{status}, pay_status = #{payStatus}, checkout_time = #{checkoutTime} " +
            "where id = #{id} and status = 1 and pay_status = 0 and biz_type = 2")
    int payGroupOrder(@Param("id") Long id,
                      @Param("status") Integer status,
                      @Param("payStatus") Integer payStatus,
                      @Param("checkoutTime") LocalDateTime checkoutTime);
}
