package com.sky.interceptor;

import com.sky.context.BaseContext;
import com.sky.security.RequirePermission;
import com.sky.service.AuditLogService;
import com.sky.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 功能权限拦截器：JWT 之后执行。
 * 没有 @RequirePermission 的接口不校验；有则必须命中角色权限。
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    @Autowired
    private PermissionService permissionService;
    @Autowired
    private AuditLogService auditLogService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        HandlerMethod method = (HandlerMethod) handler;
        RequirePermission required = method.getMethodAnnotation(RequirePermission.class);
        if (required == null) {
            required = method.getBeanType().getAnnotation(RequirePermission.class);
        }
        if (required == null) {
            return true;
        }

        String role = BaseContext.getRole();
        if (role == null || role.isEmpty()) {
            return reject(response, 401, "登录已失效，请重新登录");
        }
        if (!permissionService.hasPermission(role, required.value())) {
            try {
                auditLogService.log("PERMISSION_DENIED", required.value(), null, "DENY");
            } catch (Exception ignored) {
                // 审计失败不能覆盖原始 403
            }
            return reject(response, 403, "无权限执行该操作");
        }
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":0,\"msg\":\"" + message + "\",\"data\":null}");
        return false;
    }
}
