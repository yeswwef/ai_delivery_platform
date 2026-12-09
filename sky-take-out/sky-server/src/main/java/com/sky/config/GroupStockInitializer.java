package com.sky.config;

import com.sky.mapper.GroupSetmealMapper;
import com.sky.service.RedisStockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 启动时把团购套餐库存同步到 Redis。
 * Redis 里已有值时 setIfAbsent 不覆盖，避免重启把已扣减库存“重置”。
 */
@Component
@Slf4j
public class GroupStockInitializer {

    @Autowired
    private GroupSetmealMapper groupSetmealMapper;

    @Autowired
    private RedisStockService redisStockService;

    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        try {
            List<Map<String, Object>> rows = groupSetmealMapper.listStock();
            for (Map<String, Object> row : rows) {
                Object id = row.get("id");
                Object stock = row.get("stock");
                if (id instanceof Number && stock instanceof Number) {
                    redisStockService.reset(
                            ((Number) id).longValue(),
                            ((Number) stock).intValue());
                }
            }
            log.info("group stock warm-up done, size={}", rows.size());
        } catch (Exception e) {
            log.error("group stock warm-up failed", e);
        }
    }
}
