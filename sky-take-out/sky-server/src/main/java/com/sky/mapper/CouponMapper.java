package com.sky.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface CouponMapper {

    @Select("select c.id, c.template_id as templateId, c.store_id as storeId, " +
            "coalesce(c.scope,t.scope,'STORE') as scope, c.code, c.status, " +
            "c.expire_time as expireTime, t.name, t.amount, t.min_amount as minAmount " +
            "from user_coupon c join coupon_template t on c.template_id=t.id " +
            "where c.user_id=#{userId} and c.status='UNUSED' " +
            "and (coalesce(c.scope,t.scope,'STORE') in ('ALL','PLATFORM') or c.store_id=#{storeId}) " +
            "and c.expire_time > now() order by t.amount desc")
    List<Map<String, Object>> listAvailable(@Param("userId") Long userId,
                                            @Param("storeId") Long storeId);

    @Select("select c.id, c.user_id as userId, c.template_id as templateId, c.store_id as storeId, " +
            "coalesce(c.scope,t.scope,'STORE') as scope, c.status, c.expire_time as expireTime, " +
            "t.name, t.amount, t.min_amount as minAmount " +
            "from user_coupon c join coupon_template t on c.template_id=t.id " +
            "where c.id=#{id} and c.user_id=#{userId}")
    Map<String, Object> getById(@Param("id") Long id, @Param("userId") Long userId);

    @Update("update user_coupon set status='LOCKED' where id=#{id} and user_id=#{userId} " +
            "and status='UNUSED' and expire_time > now()")
    int lock(@Param("id") Long id, @Param("userId") Long userId);

    @Update("update user_coupon set status='USED', order_id=#{orderId}, use_time=now() " +
            "where id=#{id} and user_id=#{userId} and status='LOCKED'")
    int markUsed(@Param("id") Long id, @Param("userId") Long userId, @Param("orderId") Long orderId);

    @Update("update user_coupon set status=case when expire_time < now() then 'EXPIRED' else 'UNUSED' end, " +
            "order_id=null, use_time=null where order_id=#{orderId} and status in ('LOCKED','USED')")
    int restoreByOrder(@Param("orderId") Long orderId);
}
