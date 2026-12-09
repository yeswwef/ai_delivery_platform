package com.sky.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface StoreQueryMapper {

    @Select("select id, store_id as storeId, type, title, rules_json as rulesJson, " +
            "start_time as startTime, end_time as endTime " +
            "from store_promotion where store_id = #{storeId} and status = 1 " +
            "and (start_time is null or start_time <= now()) " +
            "and (end_time is null or end_time >= now()) order by id desc")
    List<Map<String, Object>> listPromotions(Long storeId);
}
