package com.sky.controller.user;


import com.sky.entity.Store;
import com.sky.mapper.StoreMapper;
import com.sky.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController("userShop")
@RequestMapping("/user/shop")
@Slf4j
public class ShopController {
    @Autowired
    private RedisTemplate redisTemplate;
    @Autowired
    private StoreMapper storeMapper;

    @GetMapping("/status")
    public Result<Integer> getStatus(@RequestParam(value = "storeId", required = false) Long storeId){
        Long sid = storeId != null ? storeId : 1L;
        Store store = storeMapper.getById(sid);
        Integer status = store == null ? null : store.getBusinessStatus();
        if (status == null) {
            status = (Integer) redisTemplate.opsForValue().get("SHOP_STATUS");
        }
        log.info("获取营业状态 storeId={} status={}", sid, status);
        return Result.success(status);
    }
}
