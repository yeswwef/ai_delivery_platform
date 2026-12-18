package com.sky.controller.admin;


import com.sky.context.BaseContext;
import com.sky.entity.Store;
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
        log.info("设置营业状态 {} storeId={}", status==1 ? "营业中" : "打烊中", storeId);
        if (storeId != null) {
            storeMapper.updateBusinessStatus(storeId, status);
        }
        redisTemplate.opsForValue().set("SHOP_STATUS", status);
        return Result.success();
    }


    @RequirePermission("store:read")
    @GetMapping("/status")
    public Result<Integer> getStatus(){
        Long storeId = BaseContext.getStoreId();
        if (storeId != null) {
            Store store = storeMapper.getById(storeId);
            if (store != null) {
                log.info("获取营业状态 storeId={} businessStatus={}", storeId, store.getBusinessStatus());
                return Result.success(store.getBusinessStatus());
            }
        }
        Integer status = (Integer) redisTemplate.opsForValue().get("SHOP_STATUS");
        log.info("获取营业状态 {}" ,status);
        return Result.success(status);
    }
}
