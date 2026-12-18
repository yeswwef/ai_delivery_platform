package com.sky.rider.controller;

import com.sky.result.Result;
import com.sky.rider.service.RiderAuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/rider/status")
public class RiderStatusController {

    @Autowired
    private RiderAuthService authService;

    @PostMapping("/online")
    public Result<Map<String, Object>> online() {
        return Result.success(authService.online());
    }

    @PostMapping("/offline")
    public Result<Map<String, Object>> offline() {
        return Result.success(authService.offline());
    }
}
