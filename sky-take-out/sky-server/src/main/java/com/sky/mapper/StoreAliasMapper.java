package com.sky.mapper;

import com.sky.entity.StoreAlias;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface StoreAliasMapper {
    @Select("select * from store_alias order by length(alias) desc")
    List<StoreAlias> listAll();
}
