package com.sky.rider.controller;

import com.sky.exception.OrderBusinessException;
import com.sky.result.Result;
import com.sky.rider.service.RiderAuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/rider/auth")
public class RiderAuthController {

    @Autowired
    private RiderAuthService authService;

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String phone = body == null ? null : body.get("phone");
        String password = body == null ? null : body.get("password");
        if (phone == null || phone.trim().isEmpty() || password == null || password.isEmpty()) {
            throw new OrderBusinessException("请输入手机号和密码");
        }
        return Result.success(authService.login(phone.trim(), password));
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        return Result.success(authService.me());
    }
}
