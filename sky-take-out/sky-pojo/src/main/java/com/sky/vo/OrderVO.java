package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.sky.entity.OrderDetail;
import com.sky.entity.Orders;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderVO extends Orders implements Serializable {

    //订单菜品信息
    private String orderDishes;

    //订单详情
    private List<OrderDetail> orderDetailList;

    //门店名称
    private String storeName;

    // 配送任务状态（WAIT_CALL / PENDING / ACCEPTED / ARRIVED_STORE / DELIVERING / DELIVERED / CANCELLED）
    private String deliveryTaskStatus;

    // 配送任务状态文案
    private String deliveryTaskStatusText;

    // 商家呼叫骑手时间
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime deliveryCalledAt;

}
