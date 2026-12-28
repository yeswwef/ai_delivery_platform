package com.sky.mapper;

import com.sky.entity.Merchant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface MerchantMapper {

    @Select("select * from merchant where id = #{id}")
    Merchant getById(Long id);

    @Select("select id, name, status from merchant order by id")
    List<Map<String, Object>> listAllOptions();
}
