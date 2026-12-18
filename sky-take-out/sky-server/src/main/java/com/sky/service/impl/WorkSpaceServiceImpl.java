package com.sky.service.impl;


import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.entity.Orders;
import com.sky.mapper.DishMapper;
import com.sky.mapper.ReportMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.service.WorkSpaceService;
import com.sky.vo.BusinessDataVO;
import com.sky.vo.DishOverViewVO;
import com.sky.vo.OrderOverViewVO;
import com.sky.vo.SetmealOverViewVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class WorkSpaceServiceImpl implements WorkSpaceService {

    @Autowired
    private ReportMapper reportMapper;
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private SetmealMapper setmealMapper;

    private Long scopedStoreId() {
        String role = BaseContext.getRole();
        if ("PLATFORM_ADMIN".equals(role) || "MERCHANT_OWNER".equals(role)) {
            return null;
        }
        return BaseContext.getStoreId();
    }

    @Override
    public BusinessDataVO businessData(LocalDateTime begin, LocalDateTime end) {
        Map map=new HashMap<>();
        map.put("end",end);
        map.put("begin",begin);
        Long storeId = scopedStoreId();
        if (storeId != null) { map.put("storeId", storeId); }
        //总订单数
        Integer orderCount=reportMapper.orderStatistics(map);
        map.put("status", Orders.COMPLETED);
        //营业额
        Double turnover= reportMapper.report(map);
        if (turnover == null) { turnover = 0.0; }
        //有效订单数
        Integer validOrderCount=reportMapper.orderStatistics(map);
        //订单完成率
        Double orderCompletionRate=0.0;
        if (orderCount!=0){
            orderCompletionRate=validOrderCount.doubleValue()/orderCount;
        }
        //平均客单价
        Double unitPrice=0.0;
        if (validOrderCount!=0){
        unitPrice=turnover/validOrderCount;
        }

        //新增用户数
        Integer newUsers=reportMapper.getStatistics(map);
        if (newUsers == null) { newUsers = 0; }

        return BusinessDataVO.builder()
                .turnover(turnover)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(orderCompletionRate)
                .unitPrice(unitPrice)
                .newUsers(newUsers)
                .build();
    }

    @Override
    public OrderOverViewVO getOrderOverView() {
        Map map = new HashMap();
        map.put("begin", LocalDateTime.now().with(LocalTime.MIN));
        Long storeId = scopedStoreId();
        if (storeId != null) { map.put("storeId", storeId); }
        map.put("status", Orders.TO_BE_CONFIRMED);
        //待接单数量
        Integer waitingOrders= reportMapper.orderStatistics(map);
        //待派送数量
        map.put("status", Orders.CONFIRMED);
        Integer deliveredOrders= reportMapper.orderStatistics(map);
        //已完成数量
        map.put("status", Orders.COMPLETED);
        Integer completedOrders= reportMapper.orderStatistics(map);
        //已取消数量
        map.put("status", Orders.CANCELLED);
        Integer cancelledOrders= reportMapper.orderStatistics(map);
        //全部订单
        map.put("status", null);
        Integer allOrders= reportMapper.orderStatistics(map);

        return OrderOverViewVO.builder()
                .waitingOrders(waitingOrders)
                .deliveredOrders(deliveredOrders)
                .completedOrders(completedOrders)
                .cancelledOrders(cancelledOrders)
                .allOrders(allOrders)
                .build();
    }

    @Override
    public DishOverViewVO getDishOverView() {
        Map map = new HashMap();
        Long storeId = scopedStoreId();
        if (storeId != null) { map.put("storeId", storeId); }
        map.put("status", StatusConstant.ENABLE);
        Integer sold = dishMapper.countByMap(map);

        map.put("status", StatusConstant.DISABLE);
        Integer disSold = dishMapper.countByMap(map);
        return DishOverViewVO.builder()
                .sold(sold)
                .discontinued(disSold)
                .build();
    }

    @Override
    public SetmealOverViewVO getSetmealOverView() {
        Map map = new HashMap();
        Long storeId = scopedStoreId();
        if (storeId != null) { map.put("storeId", storeId); }
        map.put("status", StatusConstant.ENABLE);
        Integer sold = setmealMapper.countByMap(map);

        map.put("status", StatusConstant.DISABLE);
        Integer disSold = setmealMapper.countByMap(map);

        return SetmealOverViewVO.builder()
                .sold(sold)
                .discontinued(disSold)
                .build();
    }

}
