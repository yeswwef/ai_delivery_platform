package com.sky.service;

import com.sky.context.BaseContext;
import com.sky.entity.AuditLog;
import com.sky.mapper.AuditLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditLogService {

    @Autowired
    private AuditLogMapper auditLogMapper;

    public void log(String action, String resource, String resourceId, String result) {
        AuditLog log = new AuditLog();
        log.setEmployeeId(BaseContext.getCurrentId());
        log.setMerchantId(BaseContext.getMerchantId());
        log.setStoreId(BaseContext.getStoreId());
        log.setAction(action);
        log.setResource(resource);
        log.setResourceId(resourceId);
        log.setResult(result);
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            log.setIp(request.getRemoteAddr());
            log.setUserAgent(request.getHeader("User-Agent"));
        }
        auditLogMapper.insert(log);
    }
}
