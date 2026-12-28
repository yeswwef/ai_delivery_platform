package com.sky.mapper;


import com.github.pagehelper.Page;
import com.sky.anntation.AutoFill;
import com.sky.dto.DishPageQueryDTO;
import com.sky.entity.Dish;
import com.sky.entity.DishFlavor;
import com.sky.enumeration.OperationType;
import com.sky.vo.DishVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface DishMapper {
    @AutoFill(value = OperationType.INSERT)
    void insert(Dish dish);

    Page<DishVO> pageQuery(DishPageQueryDTO dishPageQueryDTO);

    @Select("select * from dish where id = #{id}")
    Dish getById(Long id);


    void deleteBatch(List<Long> ids);

    void update(Dish dish);

    @Update("update dish set cost_price = null where id = #{id}")
    void clearCostPrice(Long id);

    List<Dish> list(Dish  dish);

    Integer countByMap(Map map);
}
