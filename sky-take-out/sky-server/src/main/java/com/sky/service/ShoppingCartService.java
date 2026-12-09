package com.sky.service;

import com.sky.dto.ShoppingCartDTO;
import com.sky.entity.ShoppingCart;

import java.util.List;

public interface ShoppingCartService {
    void add(ShoppingCartDTO shoppingCartDTO);

    List<ShoppingCart> list(Long storeId);

    void clean(Long storeId);

    void sub(ShoppingCartDTO shoppingCartDTO);
}
