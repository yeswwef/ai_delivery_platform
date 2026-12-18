package com.sky.interceptor;

import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.entity.Employee;
import com.sky.mapper.EmployeeMapper;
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
    @Autowired
    private EmployeeMapper employeeMapper;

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
                    ? null : Long.valueOf(claims.get(JwtClaimsConstant.MERCHANT_ID).toString());
            Long storeId = claims.get(JwtClaimsConstant.STORE_ID) == null
                    ? null : Long.valueOf(claims.get(JwtClaimsConstant.STORE_ID).toString());
            String role = claims.get(JwtClaimsConstant.ROLE) == null
                    ? null : claims.get(JwtClaimsConstant.ROLE).toString();
            String dataScope = claims.get(JwtClaimsConstant.DATA_SCOPE) == null
                    ? null : claims.get(JwtClaimsConstant.DATA_SCOPE).toString();
            if (role == null || dataScope == null) {
                // V36 之前签发的旧 token 没有角色/数据范围，要求重新登录，避免降级成默认权限
                log.warn("admin jwt missing role/dataScope, empId={}", empId);
                response.setStatus(401);
                return false;
            }
            Employee employee = employeeMapper.getById(empId);
            Integer tokenVersion = claims.get(JwtClaimsConstant.TOKEN_VERSION) == null
                    ? 0 : Integer.valueOf(claims.get(JwtClaimsConstant.TOKEN_VERSION).toString());
            if (employee == null || employee.getStatus() == null || employee.getStatus() != 1
                    || (employee.getTokenVersion() == null ? 0 : employee.getTokenVersion()) != tokenVersion) {
                log.warn("admin account disabled or token revoked, empId={}", empId);
                response.setStatus(401);
                return false;
            }
            if ("PLATFORM_ADMIN".equals(role) && isStoreWrite(request)) {
                log.warn("platform account blocked on store write api, uri={}", request.getRequestURI());
                response.setStatus(403);
                response.setCharacterEncoding("UTF-8");
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":0,\"msg\":\"平台账号不能直接操作门店数据\",\"data\":null}");
                return false;
            }
            BaseContext.setCurrentId(empId);
            BaseContext.setMerchantId(merchantId);
            BaseContext.setStoreId(storeId);
            BaseContext.setRole(role);
            BaseContext.setDataScope(dataScope);
            log.info("admin jwt ok empId={} merchantId={} storeId={} role={}", empId, merchantId, storeId, role);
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

    /**
     * 门店级数据写接口：平台账号不绑定门店，禁止直接写（平台只读 + 平台接口）。
     */
    private boolean isStoreWrite(HttpServletRequest request) {
        String method = request.getMethod();
        if (!"POST".equalsIgnoreCase(method) && !"PUT".equalsIgnoreCase(method)
                && !"DELETE".equalsIgnoreCase(method)) {
            return false;
        }
        String uri = request.getRequestURI();
        String[] prefixes = {"/admin/dish", "/admin/setmeal", "/admin/category", "/admin/order",
                "/admin/shop", "/admin/group", "/admin/common"};
        for (String prefix : prefixes) {
            if (uri.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
