package com.sky.mapper;

import com.sky.entity.Store;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface StoreMapper {

    @Select("select * from store where id = #{id}")
    Store getById(Long id);

    @Select("select * from store where merchant_id = #{merchantId} and status = 1 order by id asc")
    List<Store> listByMerchantId(Long merchantId);

    @Select("select count(*) from store where merchant_id = #{merchantId} and id = #{storeId} and status = 1")
    int exists(@Param("merchantId") Long merchantId, @Param("storeId") Long storeId);

    @Select("select * from store where status = 1 order by id asc")
    List<Store> listActive();
}
