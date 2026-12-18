package com.sky.agent.controller;

import com.sky.agent.service.UserRefundService;
import com.sky.context.BaseContext;
import com.sky.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/user/order/refund")
@RequiredArgsConstructor
public class UserRefundController {
    private final UserRefundService userRefundService;

    @PostMapping("/apply")
    public Result<Map<String, Object>> apply(@RequestBody Map<String, Object> body) {
        Object orderIdObj = body.get("orderId");
        if (orderIdObj == null) return Result.error("订单号不能为空");
        Long orderId = Long.valueOf(String.valueOf(orderIdObj));
        String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
        try {
            return Result.success(userRefundService.apply(BaseContext.getCurrentId(), orderId, reason));
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/status/{orderId}")
    public Result<Map<String, Object>> status(@PathVariable Long orderId) {
        return Result.success(userRefundService.status(BaseContext.getCurrentId(), orderId));
    }
}
