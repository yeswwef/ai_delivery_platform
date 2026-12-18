package com.sky.rider.controller;

import com.sky.result.Result;
import com.sky.rider.service.RiderIncomeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/rider/income")
public class RiderIncomeController {

    @Autowired
    private RiderIncomeService incomeService;

    @GetMapping("/summary")
    public Result<Map<String, Object>> summary(@RequestParam(required = false) Integer days) {
        return Result.success(incomeService.summary(days));
    }

    @GetMapping("/ledger")
    public Result<Object> ledger(@RequestParam(required = false) Integer page,
                                 @RequestParam(required = false) Integer pageSize) {
        return Result.success(incomeService.ledger(page, pageSize));
    }
}
