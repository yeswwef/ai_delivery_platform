package com.sky.service;

import com.sky.entity.Store;
import com.sky.vo.StoreVO;

import java.util.List;

public interface StoreService {

    Store getById(Long id);

    Store currentStore();

    List<Store> listByCurrentMerchant();

    /**
     * 用户端可选门店列表：虚拟门店场景不做定位/距离计算，按门店 ID 返回全部营业门店。
     */
    List<StoreVO> listSelectable();
}
