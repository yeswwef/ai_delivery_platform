package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.vo.GroupSetmealVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface GroupSetmealMapper {

    Page<GroupSetmealVO> pageQuery(@Param("name") String name,
                                   @Param("status") Integer status,
                                   @Param("categoryId") Long categoryId,
                                   @Param("storeIds") List<Long> storeIds);

    GroupSetmealVO getById(Long id);

    @Update("update setmeal set stock = stock - #{quantity}, sold = sold + #{quantity} " +
            "where id = #{id} and channel = 'GROUP' and status = 1 and stock >= #{quantity}")
    int decrementStock(@Param("id") Long id, @Param("quantity") Integer quantity);

    @Update("update setmeal set stock = stock + #{quantity}, sold = greatest(sold - #{quantity}, 0) " +
            "where id = #{id} and channel = 'GROUP'")
    int incrementStock(@Param("id") Long id, @Param("quantity") Integer quantity);

    @Update("update setmeal set status = #{status} where id = #{id} and channel = 'GROUP'")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    @Select("select id, stock from setmeal where channel = 'GROUP'")
    List<Map<String, Object>> listStock();
}
