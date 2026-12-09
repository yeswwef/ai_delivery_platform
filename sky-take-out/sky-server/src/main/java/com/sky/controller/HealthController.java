package com.sky.controller;

import com.sky.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 根路径探活，避免直接访问 8099 时出现 Whitelabel 404。
 */
@RestController
public class HealthController {

    @GetMapping({"/", "/health"})
    public Result<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("app", "sky-take-out");
        data.put("status", "UP");
        data.put("java", System.getProperty("java.version"));
        data.put("api", "/admin/**  /user/**");
        return Result.success(data);
    }
}
