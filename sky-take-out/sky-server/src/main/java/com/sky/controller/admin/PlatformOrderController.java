package com.sky.controller.admin;

import com.sky.dto.OrdersPageQueryDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.PlatformOrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 平台管理员全局订单视图。只读，不允许平台直接改门店订单状态。
 */
@RestController
@RequestMapping("/admin/platform/orders")
public class PlatformOrderController {

    @Autowired
    private PlatformOrderService service;

    @RequirePermission("platform:cross-store")
    @GetMapping
    public Result<PageResult> page(OrdersPageQueryDTO dto) {
        return Result.success(service.page(dto));
    }

    @RequirePermission("platform:cross-store")
    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(service.detail(id));
    }
}
