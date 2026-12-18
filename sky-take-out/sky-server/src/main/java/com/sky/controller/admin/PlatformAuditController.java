package com.sky.controller.admin;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.entity.AuditLog;
import com.sky.mapper.AuditLogMapper;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 平台审计日志。
 */
@RestController
@RequestMapping("/admin/audit")
@RequiredArgsConstructor
public class PlatformAuditController {

    private final AuditLogMapper auditLogMapper;

    @RequirePermission("platform:cross-store")
    @GetMapping("/list")
    public Result<List<AuditLog>> list() {
        return Result.success(auditLogMapper.listRecent());
    }

    @RequirePermission("platform:cross-store")
    @GetMapping("/page")
    public Result<PageResult> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime beginTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime) {
        PageHelper.startPage(page, size);
        Page<AuditLog> p = auditLogMapper.pageQuery(operator, action, result, storeId, beginTime, endTime);
        return Result.success(new PageResult(p.getTotal(), p));
    }
}
