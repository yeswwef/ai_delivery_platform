package com.sky.service.impl;

import com.sky.context.BaseContext;
import com.sky.dto.ShoppingCartDTO;
import com.sky.entity.Dish;
import com.sky.entity.Setmeal;
import com.sky.entity.ShoppingCart;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.service.ShoppingCartService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ShoppingCartServiceImpl implements ShoppingCartService {
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private SetmealMapper setmealMapper;

    @Override
    public void add(ShoppingCartDTO shoppingCartDTO) {
        //获取shoppingcart，获取菜品信息
        ShoppingCart shoppingCart=new ShoppingCart();
        BeanUtils.copyProperties(shoppingCartDTO,shoppingCart);
        Long userId=BaseContext.getCurrentId();
        Long storeId = shoppingCartDTO.getStoreId() == null ? 1L : shoppingCartDTO.getStoreId();
        shoppingCart.setUserId(userId);
        shoppingCart.setStoreId(storeId);
        //查询已存在的数据库中是否存在该菜品的信息，用于后续判断
        List<ShoppingCart> list= shoppingCartMapper.list(shoppingCart);
        //获取菜品口味信息
        if (list!= null && !list.isEmpty()){
            ShoppingCart cart=list.get(0);
            cart.setNumber(cart.getNumber()+1);
            shoppingCartMapper.updateNumberById(cart);
        }else{
            Long dishId=shoppingCartDTO.getDishId();
            if (dishId!=null){
                Dish dish=dishMapper.getById(dishId);
                if (dish == null || (dish.getStoreId() != null && !storeId.equals(dish.getStoreId()))) {
                    throw new IllegalArgumentException("菜品不属于当前门店");
                }
                shoppingCart.setName(dish.getName());
                shoppingCart.setImage(dish.getImage());
                shoppingCart.setAmount(dish.getPrice());
            }else {
                Long setmealId=shoppingCartDTO.getSetmealId();
                Setmeal setmeal=setmealMapper.getById(setmealId);
                if (setmeal == null || (setmeal.getStoreId() != null && !storeId.equals(setmeal.getStoreId()))) {
                    throw new IllegalArgumentException("套餐不属于当前门店");
                }
                shoppingCart.setName(setmeal.getName());
                shoppingCart.setImage(setmeal.getImage());
                shoppingCart.setAmount(setmeal.getPrice());
            }
            shoppingCart.setNumber(1);
            shoppingCart.setCreateTime(LocalDateTime.now());
            shoppingCartMapper.insert(shoppingCart);
        }

    }

    @Override
    public List<ShoppingCart> list(Long storeId) {
        Long userId=BaseContext.getCurrentId();
        Long currentStoreId = storeId == null ? 1L : storeId;
        ShoppingCart shoppingCart=ShoppingCart.builder().
                userId(userId).
                storeId(currentStoreId).
                build();
        List<ShoppingCart> list =shoppingCartMapper.list(shoppingCart);
        return list;
    }

    @Override
    public void clean(Long storeId) {
        Long userId=BaseContext.getCurrentId();
        shoppingCartMapper.deleteByUserAndStore(userId, storeId == null ? 1L : storeId);
    }

    @Override
    public void sub(ShoppingCartDTO shoppingCartDTO) {
        ShoppingCart shoppingCart=new ShoppingCart();
        BeanUtils.copyProperties(shoppingCartDTO,shoppingCart);
        Long userId=BaseContext.getCurrentId();
        Long storeId = shoppingCartDTO.getStoreId() == null ? 1L : shoppingCartDTO.getStoreId();
        shoppingCart.setUserId(userId);
        shoppingCart.setStoreId(storeId);

        List<ShoppingCart> list=shoppingCartMapper.list(shoppingCart);

        if (list!=null && !list.isEmpty()){
            shoppingCart = list.get(0);
            int number=shoppingCart.getNumber();
            Long id=shoppingCart.getId();
            if (number==1){
                shoppingCartMapper.deleteById2(id);
            }else{
                shoppingCart.setNumber(shoppingCart.getNumber()-1);
                shoppingCartMapper.updateNumberById(shoppingCart);
            }
        }
    }
}
