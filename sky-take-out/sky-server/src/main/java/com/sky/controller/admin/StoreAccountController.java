package com.sky.controller.admin;

import com.sky.context.BaseContext;
import com.sky.exception.BaseException;
import com.sky.mapper.StoreAccountMapper;
import com.sky.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/store/accounts")
@RequiredArgsConstructor
public class StoreAccountController {

    private final StoreAccountMapper storeAccountMapper;

    private void requireHeadquarter() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null || storeId != 1L) {
            throw new BaseException("只有总部账号可以管理门店账号");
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
        row.put("name", name.isEmpty() ? "门店店长" : name);
        row.put("username", username);
        row.put("password", password);
        row.put("phone", phone.isEmpty() ? null : phone);
        storeAccountMapper.insert(row);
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
        return Result.success();
    }

    @PutMapping("/{id}/status")
    public Result<Void> status(@PathVariable Long id, @RequestParam Integer status) {
        requireHeadquarter();
        storeAccountMapper.updateStatus(id, BaseContext.getMerchantId(), status);
        return Result.success();
    }
}
