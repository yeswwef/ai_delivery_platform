package com.sky.controller.user;

import com.sky.context.BaseContext;
import com.sky.result.Result;
import com.sky.rider.service.RiderTaskService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 用户端订单配送进度。
 */
@RestController
@RequestMapping("/user/order")
public class UserOrderDeliveryController {

    @Autowired
    private RiderTaskService riderTaskService;

    @GetMapping("/{id}/delivery")
    public Result<Map<String, Object>> delivery(@PathVariable Long id) {
        return Result.success(riderTaskService.deliveryProgress(id, BaseContext.getCurrentId()));
    }
}
