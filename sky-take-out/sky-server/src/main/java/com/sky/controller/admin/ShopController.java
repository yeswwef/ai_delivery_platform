package com.sky.controller.admin;


import com.sky.context.BaseContext;
import com.sky.entity.Store;
import com.sky.exception.StoreAccessException;
import com.sky.mapper.StoreMapper;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;

import jakarta.websocket.server.PathParam;
import com.sky.security.RequirePermission;

@RestController("adminShop")
@RequestMapping("/admin/shop")
@Slf4j
public class ShopController {

    @Autowired
    private RedisTemplate redisTemplate;
    @Autowired
    private StoreMapper storeMapper;

    @RequirePermission("store:write")
    @PutMapping("/{status}")
    public Result setStatus(@PathVariable Integer status){
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new StoreAccessException("当前登录缺少门店上下文，请先在门店账号下操作营业状态");
        }
        log.info("设置营业状态 {} storeId={}", status==1 ? "营业中" : "打烊中", storeId);
        storeMapper.updateBusinessStatus(storeId, status);
        redisTemplate.opsForValue().set("SHOP_STATUS:" + storeId, status);
        return Result.success();
    }


    @RequirePermission("store:read")
    @GetMapping("/status")
    public Result<Integer> getStatus(){
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new StoreAccessException("当前登录缺少门店上下文，请先在门店账号下查看营业状态");
        }
        Store store = storeMapper.getById(storeId);
        if (store == null) {
            throw new StoreAccessException("门店不存在");
        }
        log.info("获取营业状态 storeId={} businessStatus={}", storeId, store.getBusinessStatus());
        return Result.success(store.getBusinessStatus());
    }
}
