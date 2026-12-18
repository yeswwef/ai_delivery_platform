package com.sky.rider.controller;

import com.sky.result.Result;
import com.sky.rider.entity.DeliveryException;
import com.sky.rider.service.RiderTaskService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/rider/exceptions")
public class RiderExceptionController {

    @Autowired
    private RiderTaskService taskService;

    @GetMapping
    public Result<List<DeliveryException>> list() {
        return Result.success(taskService.myExceptions());
    }
}
