package com.sky.rider.service;

import com.sky.exception.OrderBusinessException;
import com.sky.rider.config.RiderProperties;
import com.sky.rider.context.RiderContext;
import com.sky.rider.entity.Rider;
import com.sky.rider.util.RiderTime;
import com.sky.rider.exception.RiderForbiddenException;
import com.sky.rider.mapper.RiderMapper;
import com.sky.utils.JwtUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 骑手登录、准入校验、上下线。
 */
@Service
@Slf4j
public class RiderAuthService {

    @Autowired
    private RiderMapper riderMapper;
    @Autowired
    private RiderProperties riderProperties;

    public Map<String, Object> login(String phone, String password) {
        if (phone == null || phone.trim().isEmpty() || password == null || password.isEmpty()) {
            throw new OrderBusinessException("请输入手机号和密码");
        }
        Rider rider = riderMapper.getByPhone(phone.trim());
        if (rider == null) {
            throw new OrderBusinessException("账号不存在");
        }
        if (!passwordMatches(password, rider.getPasswordHash())) {
            throw new OrderBusinessException("密码错误");
        }
        checkAdmission(rider);
        Map<String, Object> claims = new HashMap<>();
        claims.put("riderId", rider.getId());
        claims.put("phone", rider.getPhone());
        claims.put("name", rider.getName());
        claims.put("tokenVersion", rider.getTokenVersion() == null ? 0 : rider.getTokenVersion());
        String token = JwtUtil.createJWT(riderProperties.getJwtSecretKey(), riderProperties.getTtl(), claims);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("rider", safeRider(rider));
        return data;
    }

    public Map<String, Object> me() {
        Rider rider = requireCurrentRider();
        return safeRider(rider);
    }

    public Map<String, Object> online() {
        Rider rider = requireCurrentRider();
        checkAdmission(rider);
        String next = rider.getActiveTasks() != null && rider.getActiveTasks() > 0 ? "BUSY" : "ONLINE";
        riderMapper.updateStatus(rider.getId(), next);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", next);
        data.put("activeTasks", rider.getActiveTasks() == null ? 0 : rider.getActiveTasks());
        data.put("maxConcurrent", rider.getMaxConcurrent());
        return data;
    }

    public Map<String, Object> offline() {
        Rider rider = requireCurrentRider();
        riderMapper.updateStatus(rider.getId(), "OFFLINE");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "OFFLINE");
        data.put("activeTasks", rider.getActiveTasks() == null ? 0 : rider.getActiveTasks());
        return data;
    }

    public Rider requireCurrentRider() {
        Long riderId = RiderContext.getRiderId();
        if (riderId == null) {
            throw new RiderForbiddenException("骑手未登录");
        }
        Rider rider = riderMapper.getById(riderId);
        if (rider == null || rider.getEnabled() == null || rider.getEnabled() != 1) {
            throw new RiderForbiddenException("骑手账号不可用");
        }
        return rider;
    }

    /** 健康证/培训/启用准入校验（登录、上线、接单都依赖）。 */
    public void checkAdmission(Rider rider) {
        if (rider.getEnabled() == null || rider.getEnabled() != 1) {
            throw new RiderForbiddenException("账号已禁用");
        }
        if (!"APPROVED".equals(rider.getHealthCertStatus())) {
            throw new RiderForbiddenException("实名/健康证未通过审核");
        }
        if (rider.getTrainingPassed() == null || rider.getTrainingPassed() != 1) {
            throw new RiderForbiddenException("未完成线上培训");
        }
        if (rider.getHealthCertExpire() != null && rider.getHealthCertExpire().isBefore(LocalDate.now())) {
            throw new RiderForbiddenException("健康证已过期");
        }
    }

    public static Map<String, Object> safeRider(Rider r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("phone", r.getPhone());
        m.put("name", r.getName());
        m.put("avatar", r.getAvatar());
        m.put("storeId", r.getStoreId());
        m.put("status", r.getStatus());
        m.put("enabled", r.getEnabled());
        m.put("healthCertStatus", r.getHealthCertStatus());
        m.put("healthCertExpire", r.getHealthCertExpire() == null ? null : r.getHealthCertExpire().toString());
        m.put("trainingPassed", r.getTrainingPassed());
        m.put("activeTasks", r.getActiveTasks());
        m.put("maxConcurrent", r.getMaxConcurrent());
        m.put("balance", r.getBalance());
        m.put("createdAt", RiderTime.fmt(r.getCreatedAt()));
        return m;
    }

    public static boolean passwordMatches(String password, String stored) {
        if (password == null || stored == null) {
            return false;
        }
        if (stored.startsWith("{sha256}")) {
            return stored.equalsIgnoreCase("{sha256}" + sha256Hex(password));
        }
        if (stored.matches("(?i)[0-9a-f]{32}")) {
            return stored.equalsIgnoreCase(md5Hex(password));
        }
        return password.equals(stored);
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String md5Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format("%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 不可用", e);
        }
    }
}
