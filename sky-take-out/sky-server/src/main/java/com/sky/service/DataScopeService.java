package com.sky.service;

import com.sky.context.BaseContext;
import com.sky.exception.StoreAccessException;
import com.sky.mapper.StoreMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 后台数据范围解析：把当前登录角色转换为可访问门店集合。
 * - PLATFORM_ADMIN：null 表示不限制
 * - MERCHANT_OWNER：当前商户下的全部门店 ID
 * - STORE_MANAGER / STORE_STAFF：当前门店
 * 缺少上下文或范围为空时 fail-closed，避免越权或把 null 当作“全部”。
 */
@Service
@RequiredArgsConstructor
public class DataScopeService {

    private final StoreMapper storeMapper;

    public boolean isPlatformAdmin() {
        return "PLATFORM_ADMIN".equals(BaseContext.getRole());
    }

    public boolean isAdminContext() {
        return BaseContext.getRole() != null;
    }

    public List<Long> storeIds() {
        String role = BaseContext.getRole();
        if ("PLATFORM_ADMIN".equals(role)) {
            return null;
        }
        if ("MERCHANT_OWNER".equals(role)) {
            Long merchantId = BaseContext.getMerchantId();
            if (merchantId == null) {
                throw new StoreAccessException("当前登录缺少商户上下文，请重新登录");
            }
            List<Long> ids = storeMapper.listIdsByMerchantId(merchantId);
            if (ids == null || ids.isEmpty()) {
                throw new StoreAccessException("当前商户暂无可用门店");
            }
            return ids;
        }
        if ("STORE_MANAGER".equals(role) || "STORE_STAFF".equals(role)) {
            Long storeId = BaseContext.getStoreId();
            if (storeId == null) {
                throw new StoreAccessException("当前登录缺少门店上下文，请重新登录");
            }
            return Collections.singletonList(storeId);
        }
        throw new StoreAccessException("当前账号缺少数据范围信息，请重新登录");
    }

    public void assertStoreAllowed(Long storeId) {
        if (storeId == null) {
            throw new StoreAccessException("缺少门店ID");
        }
        if (isPlatformAdmin()) {
            return;
        }
        List<Long> allowed = storeIds();
        if (!allowed.contains(storeId)) {
            throw new StoreAccessException("无权访问其他商户或门店的数据");
        }
    }

    public Long resolveSingleStoreId(Long requestedStoreId) {
        if (requestedStoreId != null) {
            assertStoreAllowed(requestedStoreId);
            return requestedStoreId;
        }
        List<Long> allowed = storeIds();
        if (allowed == null) {
            throw new StoreAccessException("请指定门店");
        }
        Long ctx = BaseContext.getStoreId();
        if (ctx != null && allowed.contains(ctx)) {
            return ctx;
        }
        if (allowed.size() == 1) {
            return allowed.get(0);
        }
        throw new StoreAccessException("请选择要操作的门店");
    }
}
