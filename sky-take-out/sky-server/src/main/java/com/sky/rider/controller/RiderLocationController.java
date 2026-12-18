package com.sky.rider.controller;

import com.sky.exception.OrderBusinessException;
import com.sky.result.Result;
import com.sky.rider.service.RiderLocationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

@RestController
@RequestMapping("/rider/location")
public class RiderLocationController {

    @Autowired
    private RiderLocationService locationService;

    @PostMapping
    public Result<Map<String, Object>> report(@RequestBody Map<String, Object> body) {
        if (body == null || body.get("lat") == null || body.get("lng") == null) {
            throw new OrderBusinessException("缺少经纬度");
        }
        try {
            BigDecimal lat = new BigDecimal(String.valueOf(body.get("lat")));
            BigDecimal lng = new BigDecimal(String.valueOf(body.get("lng")));
            return Result.success(locationService.saveLocation(lat, lng));
        } catch (NumberFormatException e) {
            throw new OrderBusinessException("经纬度格式不正确");
        }
    }
}
