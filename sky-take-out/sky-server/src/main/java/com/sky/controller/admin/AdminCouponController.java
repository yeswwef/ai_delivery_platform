package com.sky.controller.admin;

import com.sky.dto.CouponTemplateDTO;
import com.sky.result.Result;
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

    @GetMapping("/templates")
    public Result<List<Map<String, Object>>> list() {
        return Result.success(service.list());
    }

    @PostMapping("/templates")
    public Result<String> create(@RequestBody CouponTemplateDTO dto) {
        service.create(dto);
        return Result.success("ok");
    }

    @PutMapping("/templates/{id}/status")
    public Result<String> status(@PathVariable Long id, @RequestParam Integer status) {
        service.updateStatus(id, status);
        return Result.success("ok");
    }
}
