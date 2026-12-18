package com.sky.service;

import com.sky.exception.BaseException;
import com.sky.mapper.UserCenterMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class UserCenterService {

    @Autowired
    private UserCenterMapper mapper;
    @Autowired
    private StringRedisTemplate redis;

    private static final DefaultRedisScript<Long> DECR_SCRIPT = new DefaultRedisScript<>(
            "local s=tonumber(redis.call('get',KEYS[1]) or '0') " +
                    "if s>0 then return redis.call('decr',KEYS[1]) else return 0 end", Long.class);

    public void addBrowse(Long userId, Long shopId, String shopName, String shopImage) {
        mapper.addBrowse(userId, shopId == null ? 0L : shopId, shopName, shopImage, LocalDateTime.now());
    }

    public List<Map<String, Object>> browse(Long userId) {
        return mapper.listBrowse(userId);
    }

    public List<Map<String, Object>> plans() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(plan("BRONZE", "青铜会员", "9.90", 30, "每日 1 张 5 元券"));
        list.add(plan("SILVER", "白银会员", "29.90", 90, "每日 1 张 8 元券 + 优先配送"));
        list.add(plan("GOLD", "黄金会员", "69.90", 180, "每日 1 张 15 元券 + 专属客服"));
        list.add(plan("SUPREME", "至尊会员", "199.00", 365, "每日 1 张 25 元券 + 免配送费"));
        return list;
    }

    private Map<String, Object> plan(String level, String name, String price, int days, String benefit) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", level);
        m.put("name", name);
        m.put("price", new BigDecimal(price));
        m.put("days", days);
        m.put("benefit", benefit);
        return m;
    }

    public Map<String, Object> buyMembership(Long userId, String level) {
        String name;
        BigDecimal price;
        int days;
        switch (level) {
            case "BRONZE": name = "青铜会员"; price = new BigDecimal("9.90"); days = 30; break;
            case "SILVER": name = "白银会员"; price = new BigDecimal("29.90"); days = 90; break;
            case "GOLD": name = "黄金会员"; price = new BigDecimal("69.90"); days = 180; break;
            case "SUPREME": name = "至尊会员"; price = new BigDecimal("199.00"); days = 365; break;
            default: throw new BaseException("会员等级不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        mapper.insertMembership(userId, level, price, now, now.plusDays(days), now);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", level);
        m.put("name", name);
        m.put("price", price);
        m.put("endTime", now.plusDays(days));
        return m;
    }

    public Map<String, Object> membership(Long userId) {
        return mapper.activeMembership(userId);
    }

    public List<Map<String, Object>> couponTemplates(Long storeId) {
        List<Map<String, Object>> list = mapper.listTemplates(storeId);
        String date = LocalDate.now().toString();
        for (Map<String, Object> m : list) {
            Long id = ((Number) m.get("id")).longValue();
            String key = "coupon:stock:" + id + ":" + date;
            Object limit = m.get("dailyLimit");
            redis.opsForValue().setIfAbsent(key, String.valueOf(limit), 2, TimeUnit.DAYS);
            String v = redis.opsForValue().get(key);
            m.put("remain", v == null ? limit : Integer.parseInt(v));
        }
        return list;
    }

    public Map<String, Object> grabCoupon(Long userId, Long templateId, Long storeId) {
        Map<String, Object> t = mapper.getTemplate(templateId, storeId);
        if (t == null) throw new BaseException("优惠券不存在");
        LocalDate today = LocalDate.now();
        String date = today.toString();
        String stockKey = "coupon:stock:" + templateId + ":" + date;
        String lockKey = "coupon:lock:" + templateId + ":" + userId;
        String token = UUID.randomUUID().toString();
        Boolean locked = redis.opsForValue().setIfAbsent(lockKey, token, 5, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(locked)) throw new BaseException("手速太快，请稍后再试");
        try {
            if (mapper.countToday(userId, templateId, today) > 0) {
                throw new BaseException("今天已经抢过这张券了");
            }
            int limit = ((Number) t.get("dailyLimit")).intValue();
            redis.opsForValue().setIfAbsent(stockKey, String.valueOf(limit), 2, TimeUnit.DAYS);
            Long ok = redis.execute(DECR_SCRIPT, Arrays.asList(stockKey));
            if (ok == null || ok <= 0) throw new BaseException("今日 50 张已抢完，明天 0 点再来");
            int validDays = ((Number) t.get("validDays")).intValue();
            String scope = String.valueOf(t.get("scope"));
            boolean platform = "ALL".equalsIgnoreCase(scope) || "PLATFORM".equalsIgnoreCase(scope);
            LocalDateTime now = LocalDateTime.now();
            try {
                mapper.insertCoupon(userId, templateId, platform ? null : storeId,
                        platform ? "PLATFORM" : "STORE",
                        "CP" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
                        today, now, now.plusDays(validDays));
            } catch (DuplicateKeyException e) {
                redis.opsForValue().increment(stockKey);
                throw new BaseException("今天已经抢过这张券了");
            }
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("templateId", templateId);
            res.put("name", t.get("name"));
            res.put("amount", t.get("amount"));
            res.put("validDays", validDays);
            return res;
        } finally {
            if (token.equals(redis.opsForValue().get(lockKey))) {
                redis.delete(lockKey);
            }
        }
    }

    public List<Map<String, Object>> myCoupons(Long userId, Long storeId) {
        mapper.expireCoupons(userId);
        return mapper.listMyCoupons(userId, storeId);
    }
}
