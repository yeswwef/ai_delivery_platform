package com.sky.controller.admin;

import com.sky.context.BaseContext;
import com.sky.exception.BaseException;
import com.sky.mapper.StoreAccountMapper;
import com.sky.result.Result;
import com.sky.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import com.sky.security.RequirePermission;

@RestController
@RequestMapping("/admin/store/accounts")
@RequiredArgsConstructor
@RequirePermission("platform:cross-store")
public class StoreAccountController {

    private final StoreAccountMapper storeAccountMapper;
    private final AuditLogService auditLogService;

    private void requireHeadquarter() {
        String role = BaseContext.getRole();
        if (!"PLATFORM_ADMIN".equals(role)) {
            throw new BaseException("只有平台管理员可以管理门店账号");
        }
    }

    @GetMapping
    public Result<List<Map<String, Object>>> list() {
        requireHeadquarter();
        return Result.success(storeAccountMapper.listByMerchant(BaseContext.getMerchantId()));
    }

    @PostMapping
    public Result<Void> create(@RequestBody Map<String, Object> body) {
        requireHeadquarter();
        Long merchantId = BaseContext.getMerchantId();
        Long storeId = body.get("storeId") == null ? null : Long.valueOf(String.valueOf(body.get("storeId")));
        String username = body.get("username") == null ? "" : String.valueOf(body.get("username")).trim();
        String password = body.get("password") == null ? "" : String.valueOf(body.get("password")).trim();
        String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
        String phone = body.get("phone") == null ? "" : String.valueOf(body.get("phone")).trim();
        String roleCode = body.get("roleCode") == null ? "STORE_MANAGER" : String.valueOf(body.get("roleCode")).trim();
        if (!"STORE_MANAGER".equals(roleCode) && !"STORE_STAFF".equals(roleCode)) {
            roleCode = "STORE_MANAGER";
        }
        if (storeId == null || username.length() < 3 || password.length() < 3) {
            return Result.error("门店、账号、密码不能为空，账号和密码至少 3 位");
        }
        if (storeAccountMapper.countStore(storeId, merchantId) == 0) {
            return Result.error("门店不存在或不属于当前商户");
        }
        if (storeAccountMapper.countUsername(username) > 0) {
            return Result.error("账号已存在");
        }
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("merchantId", merchantId);
        row.put("storeId", storeId);
        row.put("roleCode", roleCode);
        row.put("name", name.isEmpty() ? "门店账号" : name);
        row.put("username", username);
        row.put("password", password);
        row.put("phone", phone.length() <= 11 ? phone : "");
        storeAccountMapper.insert(row);
        auditLogService.log("ACCOUNT_CREATE", "employee", String.valueOf(row.get("id")), "SUCCESS");
        return Result.success();
    }

    @PostMapping("/{id}/reset")
    public Result<Void> reset(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        requireHeadquarter();
        String password = body.get("password") == null ? "" : String.valueOf(body.get("password")).trim();
        if (password.length() < 3) {
            return Result.error("密码至少 3 位");
        }
        storeAccountMapper.resetPassword(id, BaseContext.getMerchantId(), password);
        auditLogService.log("ACCOUNT_RESET_PASSWORD", "employee", String.valueOf(id), "SUCCESS");
        return Result.success();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @RequestParam Integer status) {
        requireHeadquarter();
        storeAccountMapper.updateStatus(id, BaseContext.getMerchantId(), status);
        auditLogService.log("ACCOUNT_STATUS", "employee", String.valueOf(id), "SUCCESS");
        return Result.success();
    }

    @PutMapping("/{id}/role")
    public Result<Void> role(@PathVariable Long id, @RequestParam String roleCode) {
        requireHeadquarter();
        if (!"STORE_MANAGER".equals(roleCode) && !"STORE_STAFF".equals(roleCode)) {
            return Result.error("角色只能是店长或店员");
        }
        storeAccountMapper.updateRole(id, BaseContext.getMerchantId(), roleCode);
        auditLogService.log("ACCOUNT_ROLE", "employee", String.valueOf(id), "SUCCESS");
        return Result.success();
    }
}
