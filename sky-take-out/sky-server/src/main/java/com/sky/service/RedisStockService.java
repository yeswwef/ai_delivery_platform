package com.sky.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;

/**
 * Redis 团购库存预扣。
 * 说明：Lua 在 Redis 内原子完成“读库存-比较-扣减”，不是分布式锁；
 * 数据库条件更新仍是最终一致性兜底。
 */
@Service
@Slf4j
public class RedisStockService {

    private static final String PREFIX = "group:stock:";

    private static final DefaultRedisScript<Long> DEDUCT_SCRIPT = new DefaultRedisScript<>(
            "local stock = tonumber(redis.call('get', KEYS[1]))\n" +
            "if stock == nil then return -1 end\n" +
            "local qty = tonumber(ARGV[1])\n" +
            "if qty == nil or qty <= 0 then return -2 end\n" +
            "if stock < qty then return 0 end\n" +
            "redis.call('decrby', KEYS[1], qty)\n" +
            "return 1",
            Long.class);

    @Autowired
    private StringRedisTemplate redisTemplate;

    public String key(Long setmealId) {
        return PREFIX + setmealId;
    }

    /** 冷启动/Redis 重启后，用数据库库存初始化；已存在则不覆盖。 */
    public void initIfAbsent(Long setmealId, Integer stock) {
        if (setmealId == null || stock == null) {
            return;
        }
        redisTemplate.opsForValue().setIfAbsent(key(setmealId), String.valueOf(stock));
    }

    /**
     * 启动时以数据库为准重置缓存。
     * 单实例部署下这样做可以修复 Redis 与 DB 的历史漂移；
     * 多实例时应改为版本号/对账任务，避免重启覆盖其他实例的扣减。
     */
    public void reset(Long setmealId, Integer stock) {
        if (setmealId == null || stock == null) {
            return;
        }
        redisTemplate.opsForValue().set(key(setmealId), String.valueOf(stock));
    }

    /**
     * @return 1 扣减成功；0 库存不足；-1 缓存未初始化；-2 参数错误
     */
    public long tryDeduct(Long setmealId, int quantity) {
        Long result = redisTemplate.execute(
                DEDUCT_SCRIPT,
                Collections.singletonList(key(setmealId)),
                String.valueOf(quantity));
        return result == null ? -1 : result;
    }

    /** 事务回滚/数据库扣减失败时补偿。 */
    public void rollback(Long setmealId, int quantity) {
        try {
            redisTemplate.opsForValue().increment(key(setmealId), quantity);
        } catch (Exception e) {
            log.error("Redis stock rollback failed, setmealId={}, qty={}", setmealId, quantity, e);
        }
    }

    /**
     * 取消/超时关单回补：只有缓存存在时才加回，避免在空 key 上凭空创建库存。
     * 缓存不存在时以数据库为准，等下一次启动预热或对账任务重建。
     */
    public void restoreIfPresent(Long setmealId, int quantity) {
        try {
            String key = key(setmealId);
            if (Boolean.TRUE.equals(redisTemplate.hasKey(key))) {
                redisTemplate.opsForValue().increment(key, quantity);
            } else {
                log.warn("Redis stock key missing, skip restore, setmealId={}, qty={}", setmealId, quantity);
            }
        } catch (Exception e) {
            log.error("Redis stock restore failed, setmealId={}, qty={}", setmealId, quantity, e);
        }
    }
}
