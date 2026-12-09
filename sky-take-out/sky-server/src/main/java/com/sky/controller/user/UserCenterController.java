package com.sky.controller.user;

import com.sky.context.BaseContext;
import com.sky.result.Result;
import com.sky.service.UserCenterService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user")
public class UserCenterController {

    @Autowired
    private UserCenterService service;

    @PostMapping("/browse")
    public Result<String> addBrowse(@RequestBody Map<String, Object> body) {
        Long shopId = body.get("shopId") == null ? 1L : Long.valueOf(String.valueOf(body.get("shopId")));
        service.addBrowse(BaseContext.getCurrentId(), shopId,
                (String) body.getOrDefault("shopName", "真香外卖"),
                (String) body.getOrDefault("shopImage", ""));
        return Result.success("ok");
    }

    @GetMapping("/browse")
    public Result<List<Map<String, Object>>> browse() {
        return Result.success(service.browse(BaseContext.getCurrentId()));
    }

    @GetMapping("/membership/plans")
    public Result<List<Map<String, Object>>> plans() {
        return Result.success(service.plans());
    }

    @GetMapping("/membership/mine")
    public Result<Map<String, Object>> mine() {
        return Result.success(service.membership(BaseContext.getCurrentId()));
    }

    @PostMapping("/membership/buy")
    public Result<Map<String, Object>> buy(@RequestBody Map<String, Object> body) {
        return Result.success(service.buyMembership(BaseContext.getCurrentId(), String.valueOf(body.get("level"))));
    }

    @GetMapping("/coupon/templates")
    public Result<List<Map<String, Object>>> templates(@RequestParam(defaultValue = "1") Long storeId) {
        return Result.success(service.couponTemplates(storeId));
    }

    @PostMapping("/coupon/grab/{id}")
    public Result<Map<String, Object>> grab(@PathVariable Long id,
                                            @RequestParam(defaultValue = "1") Long storeId) {
        return Result.success(service.grabCoupon(BaseContext.getCurrentId(), id, storeId));
    }

    @GetMapping("/coupon/mine")
    public Result<List<Map<String, Object>>> myCoupons(@RequestParam(defaultValue = "1") Long storeId) {
        return Result.success(service.myCoupons(BaseContext.getCurrentId(), storeId));
    }
}
