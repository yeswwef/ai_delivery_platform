package com.sky.controller.admin;

import com.sky.dto.CouponTemplateDTO;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.AdminCouponService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/coupon")
public class AdminCouponController {

    @Autowired
    private AdminCouponService service;

    @RequirePermission("coupon:read")
    @GetMapping("/templates")
    public Result<List<Map<String, Object>>> list() {
        return Result.success(service.list());
    }

    @RequirePermission("coupon:write")
    @PostMapping("/templates")
    public Result<String> create(@RequestBody CouponTemplateDTO dto) {
        service.create(dto);
        return Result.success("ok");
    }

    @RequirePermission("coupon:write")
    @PutMapping("/templates/{id}/status")
    public Result<String> status(@PathVariable Long id, @RequestParam Integer status) {
        service.updateStatus(id, status);
        return Result.success("ok");
    }

    @RequirePermission("platform:cross-store")
    @GetMapping("/templates/stats")
    public Result<List<Map<String, Object>>> stats() {
        return Result.success(service.stats());
    }

    @RequirePermission("platform:cross-store")
    @GetMapping("/templates/{id}/coupons")
    public Result<List<Map<String, Object>>> details(@PathVariable Long id) {
        return Result.success(service.details(id));
    }
}
