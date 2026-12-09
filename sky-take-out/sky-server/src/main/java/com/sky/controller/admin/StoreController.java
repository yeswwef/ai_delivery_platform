package com.sky.controller.admin;

import com.sky.entity.Store;
import com.sky.result.Result;
import com.sky.service.StoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/admin/store")
@RequiredArgsConstructor
public class StoreController {

    private final StoreService storeService;

    @GetMapping("/current")
    public Result<Store> current() {
        return Result.success(storeService.currentStore());
    }

    @GetMapping("/list")
    public Result<List<Store>> list() {
        return Result.success(storeService.listByCurrentMerchant());
    }
}
