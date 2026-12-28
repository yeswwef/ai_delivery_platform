package com.sky.service.impl;


import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.DishDTO;
import com.sky.exception.BaseException;
import com.sky.dto.DishPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.entity.DishFlavor;
import com.sky.exception.DeletionNotAllowedException;
import com.sky.mapper.DishFlavorMapper;
import com.sky.mapper.DishMapper;
import com.sky.mapper.SetmealDishMapper;
import com.sky.result.PageResult;
import com.sky.service.DishService;
import com.sky.vo.DishVO;
import io.lettuce.core.dynamic.annotation.Param;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.beans.beancontext.BeanContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class DishServiceImpl implements DishService {
    @Autowired
    private DishMapper dishMapper;
    @Autowired
    private DishFlavorMapper dishFlavorMapper;
    @Autowired
    private SetmealDishMapper setmealDishMapper;
    @Autowired
    private com.sky.service.DataScopeService dataScopeService;

    @Transactional
    public void saveWithFlavor(DishDTO dishDTO) {
        validateCostPrice(dishDTO.getCostPrice());
        Dish dish = new Dish();
        BeanUtils.copyProperties(dishDTO, dish);
        dish.setStoreId(requireStoreId());
//        dish.setCreateTime(LocalDateTime.now());
//        dish.setUpdateTime(LocalDateTime.now());
//        dish.setCreateUser(BaseContext.getCurrentId());
//        dish.setUpdateUser(BaseContext.getCurrentId());
        //插入菜品
        dishMapper.insert(dish);
        //插入多条口味
        Long dishId = dish.getId();
        List<DishFlavor> flavors = dishDTO.getFlavors();
        if (flavors != null && !flavors.isEmpty()) {
            flavors.forEach(dishFlavor -> {
                dishFlavor.setDishId(dishId);
            });
            dishFlavorMapper.insertBatch(flavors);
        }
    }

    @Override
    public PageResult pageQuery(DishPageQueryDTO dishPageQueryDTO) {
        dishPageQueryDTO.setStoreId(requireStoreId());
        PageHelper.startPage(dishPageQueryDTO.getPage(), dishPageQueryDTO.getPageSize());
        Page<DishVO> page =dishMapper.pageQuery(dishPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        //判断当前菜品是否在售
        for (Long id : ids) {
            Dish dish = getOwnedDish(id);
            if (dish.getStatus() == 0) {
               throw new DeletionNotAllowedException(MessageConstant.DISH_ON_SALE);
            }
        }

        // 1. 查询要删除的菜品是否关联了套餐
        List<Long> relatedSetmealIds = setmealDishMapper.getSetmealDishId(ids);
// 修正：集合非空才说明有套餐关联，不能删除
        if (relatedSetmealIds != null && !relatedSetmealIds.isEmpty()) {
            throw new DeletionNotAllowedException(MessageConstant.DISH_BE_RELATED_BY_SETMEAL);
        }

        dishMapper.deleteBatch(ids);
        dishFlavorMapper.deleteByDishId(ids);

    }

    @Override
    public DishVO getByIdWithFlavor(Long id) {
        Dish dish = getOwnedDish(id);
        List<DishFlavor> dishFlavors = dishFlavorMapper.getByFlavorId(id);

        DishVO dishVO = new DishVO();
        BeanUtils.copyProperties(dish, dishVO);
        dishVO.setFlavors(dishFlavors);
        return dishVO;
    }

    @Override
    public void update(DishDTO dishDTO) {
        getOwnedDish(dishDTO.getId());
        validateCostPrice(dishDTO.getCostPrice());
        Dish dish = new Dish();
        BeanUtils.copyProperties(dishDTO, dish);
        //设置当前记录的创建时间和修改时间

        dish.setUpdateTime(LocalDateTime.now());
        dish.setUpdateUser(BaseContext.getCurrentId());
        //修改菜品数据

        dishMapper.update(dish);
        if (dishDTO.getCostPrice() == null) {
            dishMapper.clearCostPrice(dishDTO.getId());
        }
        //删除所有口味

        dishFlavorMapper.deleteByDishId2(dishDTO.getId());

        //插入多条口味
        List<DishFlavor> flavors = dishDTO.getFlavors();
        if (flavors != null && !flavors.isEmpty()) {
            flavors.forEach(dishFlavor -> {
                dishFlavor.setDishId(dishDTO.getId());
            });
            dishFlavorMapper.insertBatch(flavors);
        }

    }

    @Override
    public void startOrStop(Integer status, Long id) {
        getOwnedDish(id);
        Dish dish = Dish.builder()
                .status(status)
                .id(id)
                .updateTime(LocalDateTime.now())
                .updateUser(BaseContext.getCurrentId())
                .build();
        dishMapper.update(dish);
    }

    @Override
    public List<Dish> list(Long categoryId) {
        Dish dish=Dish.builder()
                .categoryId(categoryId)
                .status(StatusConstant.ENABLE)
                .build();
        List<Dish> list = dishMapper.list(dish);
        if (!dataScopeService.isAdminContext()) {
            return list;
        }
        List<Long> storeIds = dataScopeService.storeIds();
        if (storeIds == null) {
            return list;
        }
        return list.stream()
                .filter(d -> d.getStoreId() != null && storeIds.contains(d.getStoreId()))
                .collect(java.util.stream.Collectors.toList());
    }



    public List<DishVO> listWithFlavor(Dish dish) {
        List<Dish> dishList = dishMapper.list(dish);

        List<DishVO> dishVOList = new ArrayList<>();

        for (Dish d : dishList) {
            DishVO dishVO = new DishVO();
            BeanUtils.copyProperties(d,dishVO);
            // 成本价仅商家经营分析使用，用户端菜单不返回
            dishVO.setCostPrice(null);

            //根据菜品id查询对应的口味
            List<DishFlavor> flavors = dishFlavorMapper.getByFlavorId(d.getId());

            dishVO.setFlavors(flavors);
            dishVOList.add(dishVO);
        }

        return dishVOList;
    }

    private Dish getOwnedDish(Long id) {
        Dish dish = dishMapper.getById(id);
        if (dish == null || !requireStoreId().equals(dish.getStoreId())) {
            throw new BaseException("无权操作其他门店的菜品");
        }
        return dish;
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new BaseException("当前登录缺少门店上下文，请重新登录");
        }
        return storeId;
    }

    private void validateCostPrice(BigDecimal costPrice) {
        if (costPrice == null) {
            return;
        }
        if (costPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BaseException("菜品成本价不能小于0");
        }
        if (costPrice.stripTrailingZeros().scale() > 2) {
            throw new BaseException("菜品成本价最多保留两位小数");
        }
        if (costPrice.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new BaseException("菜品成本价过大");
        }
    }
}
