package com.sky.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

@Mapper
public interface IdempotencyMapper {

    @Select("select id, idem_key as idemKey, biz_type as bizType, biz_id as bizId, created_at as createdAt " +
            "from idempotency_record where idem_key=#{idemKey}")
    Map<String, Object> find(@Param("idemKey") String idemKey);

    @Insert("insert into idempotency_record(idem_key, biz_type, biz_id, created_at) " +
            "values(#{idemKey}, #{bizType}, null, now())")
    int insert(@Param("idemKey") String idemKey, @Param("bizType") String bizType);

    @Update("update idempotency_record set biz_id=#{bizId} where idem_key=#{idemKey}")
    int complete(@Param("idemKey") String idemKey, @Param("bizId") Long bizId);

    @Delete("delete from idempotency_record where idem_key=#{idemKey} and biz_id is null")
    int remove(@Param("idemKey") String idemKey);
}
