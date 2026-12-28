package com.sky.service.impl;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.constant.StatusConstant;
import com.sky.context.BaseContext;
import com.sky.dto.SetmealDTO;
import com.sky.exception.BaseException;
import com.sky.dto.SetmealPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.entity.Setmeal;
import com.sky.entity.SetmealDish;
import com.sky.exception.DeletionNotAllowedException;
import com.sky.mapper.SetmealDishMapper;
import com.sky.mapper.SetmealMapper;
import com.sky.result.PageResult;
import com.sky.service.SetmealService;
import com.sky.vo.DishItemVO;
import com.sky.vo.SetmealVO;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
public class SetmealServiceImpl implements SetmealService {
    @Autowired
    private SetmealMapper setmealMapper;
    @Autowired
    private SetmealDishMapper setmealDishMapper;
    @Autowired
    private com.sky.service.DataScopeService dataScopeService;

    @Override
    public void saveSetmeal(SetmealDTO setmealDTO) {
        Setmeal setmeal=new Setmeal();
        BeanUtils.copyProperties(setmealDTO, setmeal);
        setmeal.setStoreId(requireStoreId());
        //保存套餐数据
        setmealMapper.insert(setmeal);

        Long setmealId = setmeal.getId();
        List<SetmealDish> setmealDishes = setmealDTO.getSetmealDishes();
        setmealDishes.forEach(setmealDish -> {
            setmealDish.setSetmealId(setmealId);
        });
        //保存套餐和菜品的关联关系
        setmealDishMapper.insertBatch(setmealDishes);
    }

    @Override
    public SetmealVO getById(Long id) {
        //查询套餐数据
        Setmeal setmeal=getOwnedSetmeal(id);
        //查询套餐和菜品的关联关系
        SetmealVO setmealVO=new SetmealVO();
        BeanUtils.copyProperties(setmeal, setmealVO);
        List<SetmealDish> setmealDishes=setmealDishMapper.getSetmealId(id);

        setmealVO.setSetmealDishes(setmealDishes);
        return setmealVO;
    }

    @Override
    public PageResult pageQuery(SetmealPageQueryDTO setmealPageQueryDTO) {
        setmealPageQueryDTO.setStoreId(requireStoreId());
        PageHelper.startPage(setmealPageQueryDTO.getPage(), setmealPageQueryDTO.getPageSize());
        Page<SetmealVO> page = setmealMapper.pageQuery(setmealPageQueryDTO);
        return new PageResult(page.getTotal(), page.getResult());
    }

    @Override
    public void deleteBatch(List<Long> ids) {
        ids.forEach(id -> {
            Setmeal setmeal = getOwnedSetmeal(id);
            if (setmeal.getStatus() == StatusConstant.ENABLE ) {
                //起售中的套餐不能删除
                throw new DeletionNotAllowedException(MessageConstant.SETMEAL_ON_SALE);
            }
        });
        ids.forEach(id ->{
            //删除套餐表
            setmealMapper.deleteById(id);
            //删除套餐关联的菜品表
            setmealDishMapper.deleteById(id);
        });

    }

    @Override
    public void startOrStop(Integer status, Long id) {
        getOwnedSetmeal(id);
        if(status==StatusConstant.ENABLE){
            List<Dish> dishs=setmealMapper.getDishById(id);

            dishs.forEach(dish -> {
                //dish表中的停售状态为1
                if(dish.getStatus()==1){
                    throw new DeletionNotAllowedException(MessageConstant.DISH_ON_SALE);
                }
            });
        }
        Setmeal setmeal=Setmeal.builder()
                .id(id)
                .status(status)
                .build();
        setmealMapper.update(setmeal);
    }

    @Override
    public void update(SetmealDTO setmealDTO) {
        getOwnedSetmeal(setmealDTO.getId());
        Setmeal setmeal=new Setmeal();
        BeanUtils.copyProperties(setmealDTO, setmeal);

        setmealMapper.update(setmeal);

        Long setmealId = setmealDTO.getId();
        setmealDishMapper.deleteById(setmealId);

        List<SetmealDish> setmealDishes = setmealDTO.getSetmealDishes();
        setmealDishes.forEach(setmealDish -> {
            setmealDish.setSetmealId(setmealId);
        });
        setmealDishMapper.insertBatch(setmealDishes);
    }


    public List<Setmeal> list(Setmeal setmeal) {
        List<Setmeal> list = setmealMapper.list(setmeal);
        if (!dataScopeService.isAdminContext()) {
            return list;
        }
        List<Long> storeIds = dataScopeService.storeIds();
        if (storeIds == null) {
            return list;
        }
        return list.stream()
                .filter(sm -> sm.getStoreId() != null && storeIds.contains(sm.getStoreId()))
                .collect(java.util.stream.Collectors.toList());
    }


    public List<DishItemVO> getDishItemById(Long id) {
        return setmealMapper.getDishItemBySetmealId(id);
    }

    private Setmeal getOwnedSetmeal(Long id) {
        Setmeal setmeal = setmealMapper.getById(id);
        if (setmeal == null || !requireStoreId().equals(setmeal.getStoreId())) {
            throw new BaseException("无权操作其他门店的套餐");
        }
        return setmeal;
    }

    private Long requireStoreId() {
        Long storeId = BaseContext.getStoreId();
        if (storeId == null) {
            throw new BaseException("当前登录缺少门店上下文，请重新登录");
        }
        return storeId;
    }
}

