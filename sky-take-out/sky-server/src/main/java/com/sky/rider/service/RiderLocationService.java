package com.sky.rider.service;

import com.sky.exception.OrderBusinessException;
import com.sky.rider.config.RiderProperties;
import com.sky.rider.entity.Rider;
import com.sky.rider.entity.RiderLocation;
import com.sky.rider.util.RiderTime;
import com.sky.rider.mapper.RiderLocationMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 骑手上报位置：DB 最新位置 + Redis GEO（供后续按门店附近查询）。
 */
@Service
@Slf4j
public class RiderLocationService {

    @Autowired
    private RiderLocationMapper locationMapper;
    @Autowired
    private RiderAuthService authService;
    @Autowired
    private RiderProperties riderProperties;
    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    public Map<String, Object> saveLocation(BigDecimal lat, BigDecimal lng) {
        if (lat == null || lng == null) {
            throw new OrderBusinessException("缺少经纬度");
        }
        double la = lat.doubleValue();
        double ln = lng.doubleValue();
        if (la < -90 || la > 90 || ln < -180 || ln > 180) {
            throw new OrderBusinessException("经纬度不合法");
        }
        Rider rider = authService.requireCurrentRider();
        RiderLocation loc = RiderLocation.builder()
                .riderId(rider.getId()).lat(lat).lng(lng).build();
        locationMapper.upsert(loc);
        try {
            if (stringRedisTemplate != null) {
                String key = riderProperties.getGeoKeyPrefix()
                        + (rider.getStoreId() == null ? "0" : rider.getStoreId());
                stringRedisTemplate.opsForGeo().add(key, new Point(ln, la), String.valueOf(rider.getId()));
            }
        } catch (Exception e) {
            log.warn("Redis GEO 上报失败 riderId={} err={}", rider.getId(), e.getMessage());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("riderId", rider.getId());
        data.put("lat", lat);
        data.put("lng", lng);
        data.put("updatedAt", RiderTime.fmt(LocalDateTime.now()));
        return data;
    }
}
