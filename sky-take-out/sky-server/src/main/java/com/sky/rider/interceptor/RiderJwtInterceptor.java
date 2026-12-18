package com.sky.rider.interceptor;

import com.sky.rider.config.RiderProperties;
import com.sky.rider.context.RiderContext;
import com.sky.rider.entity.Rider;
import com.sky.rider.mapper.RiderMapper;
import com.sky.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 骑手端 JWT 拦截器：header rider-token，校验骑手存在/启用/token_version。
 */
@Component
@Slf4j
public class RiderJwtInterceptor implements HandlerInterceptor {

    @Autowired
    private RiderProperties riderProperties;
    @Autowired
    private RiderMapper riderMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        String token = request.getHeader(riderProperties.getTokenName());
        try {
            Claims claims = JwtUtil.parseJWT(riderProperties.getJwtSecretKey(), token);
            Long riderId = Long.valueOf(claims.get("riderId").toString());
            Integer tokenVersion = claims.get("tokenVersion") == null
                    ? 0 : Integer.valueOf(claims.get("tokenVersion").toString());
            Rider rider = riderMapper.getById(riderId);
            if (rider == null || rider.getEnabled() == null || rider.getEnabled() != 1
                    || (rider.getTokenVersion() == null ? 0 : rider.getTokenVersion()) != tokenVersion) {
                log.warn("rider account disabled or token revoked, riderId={}", riderId);
                unauthorized(response);
                return false;
            }
            RiderContext.setRiderId(riderId);
            return true;
        } catch (Exception ex) {
            log.warn("rider jwt invalid: {}", ex.getMessage());
            unauthorized(response);
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        RiderContext.clear();
    }

    private void unauthorized(HttpServletResponse response) throws Exception {
        response.setStatus(401);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":0,\"msg\":\"骑手端登录已失效，请重新登录\",\"data\":null}");
    }
}
