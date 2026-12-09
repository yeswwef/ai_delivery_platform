package com.sky.interceptor;

import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.properties.JwtProperties;
import com.sky.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * jwt令牌校验的拦截器
 */
@Component
@Slf4j
public class JwtTokenAdminInterceptor implements HandlerInterceptor {

    @Autowired
    private JwtProperties jwtProperties;

    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String token = request.getHeader(jwtProperties.getAdminTokenName());
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
            Long empId = Long.valueOf(claims.get(JwtClaimsConstant.EMP_ID).toString());
            // 旧 token 没有门店 claim，兼容为门店 1；新 token 必须带上门店上下文。
            Long merchantId = claims.get(JwtClaimsConstant.MERCHANT_ID) == null
                    ? 1L : Long.valueOf(claims.get(JwtClaimsConstant.MERCHANT_ID).toString());
            Long storeId = claims.get(JwtClaimsConstant.STORE_ID) == null
                    ? 1L : Long.valueOf(claims.get(JwtClaimsConstant.STORE_ID).toString());
            BaseContext.setCurrentId(empId);
            BaseContext.setMerchantId(merchantId);
            BaseContext.setStoreId(storeId);
            log.info("admin jwt ok empId={} merchantId={} storeId={}", empId, merchantId, storeId);
            return true;
        } catch (Exception ex) {
            log.warn("admin jwt invalid: {}", ex.getMessage());
            response.setStatus(401);
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        BaseContext.clear();
    }
}
