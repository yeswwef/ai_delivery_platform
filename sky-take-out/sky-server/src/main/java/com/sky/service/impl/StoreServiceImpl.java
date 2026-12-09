package com.sky.service.impl;

import com.sky.context.BaseContext;
import com.sky.entity.Store;
import com.sky.exception.StoreAccessException;
import com.sky.mapper.StoreMapper;
import com.sky.service.StoreService;
import com.sky.vo.StoreVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StoreServiceImpl implements StoreService {

    private final StoreMapper storeMapper;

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
        for (Store store : stores) {
            StoreVO vo = new StoreVO();
            BeanUtils.copyProperties(store, vo);
            vo.setOpenTime(store.getOpenTime() == null ? null : store.getOpenTime().format(timeFormat));
            vo.setCloseTime(store.getCloseTime() == null ? null : store.getCloseTime().format(timeFormat));
            // 虚拟门店：不做定位与距离判断，列表仅展示门店基础信息
            vo.setDeliveryAvailable(Boolean.TRUE);
            result.add(vo);
        }
        return result;
    }
}
