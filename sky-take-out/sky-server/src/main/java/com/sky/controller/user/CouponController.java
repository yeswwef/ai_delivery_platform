package com.sky.controller.user;

import com.sky.context.BaseContext;
import com.sky.result.Result;
import com.sky.service.CouponService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/user/coupon")
public class CouponController {

    @Autowired
    private CouponService couponService;

    @GetMapping("/available")
    public Result<Object> available(@RequestParam(required = false) Long storeId,
                                    @RequestParam(required = false) BigDecimal amount) {
        Long userId = BaseContext.getCurrentId();
        Long sid = storeId == null ? 1L : storeId;
        BigDecimal goodsAmount = amount == null ? BigDecimal.ZERO : amount;
        return Result.success(couponService.available(userId, sid, goodsAmount));
    }
}
