package com.sky.service.impl;

import com.sky.context.BaseContext;
import com.sky.entity.Store;
import com.sky.entity.Merchant;
import com.sky.exception.StoreAccessException;
import com.sky.mapper.MerchantMapper;
import com.sky.mapper.StoreAccountMapper;
import com.sky.mapper.StoreMapper;
import com.sky.service.StoreService;
import com.sky.vo.StoreVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StoreServiceImpl implements StoreService {

    private final StoreMapper storeMapper;
    private final StoreAccountMapper storeAccountMapper;
    private final MerchantMapper merchantMapper;
    private final com.sky.service.DataScopeService dataScopeService;

    @Override
    public Store getById(Long id) {
        if (id == null) {
            throw new StoreAccessException("缺少门店ID");
        }
        Store store = storeMapper.getById(id);
        if (store == null || store.getStatus() == null || store.getStatus() != 1) {
            throw new StoreAccessException("门店不存在或已停用");
        }
        return store;
    }

    @Override
    public Store currentStore() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new StoreAccessException("当前登录缺少门店上下文，请重新登录");
        }
        return getById(storeId);
    }

    @Override
    public List<Store> listByCurrentMerchant() {
        Long merchantId = BaseContext.getMerchantId();
        if (merchantId == null) {
            throw new StoreAccessException("当前登录缺少商户上下文，请重新登录");
        }
        return storeMapper.listByMerchantId(merchantId);
    }

    @Override
    public List<StoreVO> listSelectable() {
        List<Store> stores = storeMapper.listActive();
        List<StoreVO> result = new ArrayList<>();
        DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("HH:mm");
        Map<Long, String> merchantNameCache = new HashMap<>();
        for (Store store : stores) {
            StoreVO vo = new StoreVO();
            BeanUtils.copyProperties(store, vo);
            if (store.getMerchantId() != null) {
                String merchantName = merchantNameCache.computeIfAbsent(store.getMerchantId(), mid -> {
                    Merchant merchant = merchantMapper.getById(mid);
                    return merchant == null ? null : merchant.getName();
                });
                vo.setMerchantName(merchantName);
            }
            vo.setOpenTime(store.getOpenTime() == null ? null : store.getOpenTime().format(timeFormat));
            vo.setCloseTime(store.getCloseTime() == null ? null : store.getCloseTime().format(timeFormat));
            // 虚拟门店：不做定位与距离判断，列表仅展示门店基础信息
            vo.setDeliveryAvailable(Boolean.TRUE);
            result.add(vo);
        }
        return result;
    }

    @Override
    @Transactional
    public Store create(Store store, String adminUsername, String adminPassword, String adminName) {
        Long merchantId = BaseContext.getMerchantId();
        if (merchantId == null) {
            throw new StoreAccessException("缺少商户上下文，请重新登录");
        }
        if (store.getName() == null || store.getName().trim().isEmpty()
                || store.getAddress() == null || store.getAddress().trim().isEmpty()) {
            throw new StoreAccessException("门店名称和地址不能为空");
        }
        store.setMerchantId(merchantId);
        store.setStatus(1);
        if (store.getBusinessStatus() == null) store.setBusinessStatus(1);
        if (store.getDeliveryRadiusM() == null) store.setDeliveryRadiusM(3000);
        if (store.getDeliveryFee() == null) store.setDeliveryFee(new java.math.BigDecimal("6.00"));
        if (store.getPackingFee() == null) store.setPackingFee(new java.math.BigDecimal("1.00"));
        if (store.getMinDeliveryAmount() == null) store.setMinDeliveryAmount(java.math.BigDecimal.ZERO);
        if (store.getLng() == null) store.setLng(new java.math.BigDecimal("119.296"));
        if (store.getLat() == null) store.setLat(new java.math.BigDecimal("26.074"));
        if (store.getOpenTime() == null) store.setOpenTime(java.time.LocalTime.of(10, 0));
        if (store.getCloseTime() == null) store.setCloseTime(java.time.LocalTime.of(22, 0));
        store.setCode("S" + System.currentTimeMillis());
        storeMapper.insert(store);
        store.setCode("S" + store.getId());
        storeMapper.update(store);

        Map<String, Object> row = new HashMap<>();
        row.put("merchantId", merchantId);
        row.put("storeId", store.getId());
        row.put("roleCode", "STORE_MANAGER");
        row.put("name", adminName == null || adminName.trim().isEmpty() ? store.getName() + "店长" : adminName.trim());
        String username = adminUsername == null || adminUsername.trim().isEmpty()
                ? "store" + store.getId() + "admin" : adminUsername.trim();
        String password = adminPassword == null || adminPassword.trim().isEmpty() ? "123456" : adminPassword.trim();
        row.put("username", username);
        row.put("password", password);
        // employee.phone 只有 11 位且非空；门店座机不写入账号手机号
        String adminPhone = store.getPhone();
        row.put("phone", adminPhone != null && adminPhone.length() == 11 ? adminPhone : "");
        storeAccountMapper.insert(row);
        return storeMapper.getById(store.getId());
    }

    @Override
    public Store update(Store store) {
        Long merchantId = BaseContext.getMerchantId();
        if (merchantId == null || store.getId() == null) {
            throw new StoreAccessException("缺少门店或商户上下文");
        }
        Store old = storeMapper.getById(store.getId());
        if (old == null || !merchantId.equals(old.getMerchantId())) {
            throw new StoreAccessException("门店不存在或不属于当前商户");
        }
        if (store.getName() == null || store.getName().trim().isEmpty()) store.setName(old.getName());
        if (store.getAddress() == null || store.getAddress().trim().isEmpty()) store.setAddress(old.getAddress());
        if (store.getDescription() == null) store.setDescription(old.getDescription());
        if (store.getStoreType() == null) store.setStoreType(old.getStoreType());
        if (store.getPhone() == null) store.setPhone(old.getPhone());
        if (store.getProvince() == null) store.setProvince(old.getProvince());
        if (store.getCity() == null) store.setCity(old.getCity());
        if (store.getDistrict() == null) store.setDistrict(old.getDistrict());
        if (store.getLng() == null) store.setLng(old.getLng());
        if (store.getLat() == null) store.setLat(old.getLat());
        if (store.getDeliveryRadiusM() == null) store.setDeliveryRadiusM(old.getDeliveryRadiusM());
        if (store.getMinDeliveryAmount() == null) store.setMinDeliveryAmount(old.getMinDeliveryAmount());
        if (store.getDeliveryFee() == null) store.setDeliveryFee(old.getDeliveryFee());
        if (store.getPackingFee() == null) store.setPackingFee(old.getPackingFee());
        if (store.getOpenTime() == null) store.setOpenTime(old.getOpenTime());
        if (store.getCloseTime() == null) store.setCloseTime(old.getCloseTime());
        if (store.getBusinessStatus() == null) store.setBusinessStatus(old.getBusinessStatus());
        if (store.getStatus() == null) store.setStatus(old.getStatus());
        store.setMerchantId(merchantId);
        if (storeMapper.update(store) == 0) {
            throw new StoreAccessException("门店不存在或不属于当前商户");
        }
        return storeMapper.getById(store.getId());
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        Long merchantId = BaseContext.getMerchantId();
        if (merchantId == null || storeMapper.updateStatus(id, status, merchantId) == 0) {
            throw new StoreAccessException("门店不存在或不属于当前商户");
        }
    }

    @Override
    public Map<String, Object> detail(Long id) {
        dataScopeService.assertStoreAllowed(id);
        Store store = storeMapper.getById(id);
        if (store == null) {
            throw new StoreAccessException("门店不存在");
        }
        Map<String, Object> result = new HashMap<>();
        result.put("store", store);
        Map<String, Object> stats = storeMapper.stats(id);
        result.put("stats", stats == null ? new HashMap<>() : stats);
        return result;
    }
}
