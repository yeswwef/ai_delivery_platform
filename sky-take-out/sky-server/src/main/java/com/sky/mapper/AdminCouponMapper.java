package com.sky.mapper;

import com.sky.dto.CouponTemplateDTO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface AdminCouponMapper {

    @Select("select id, store_id as storeId, scope, name, amount, min_amount as minAmount, " +
            "daily_limit as dailyLimit, valid_days as validDays, status " +
            "from coupon_template where (#{hq}=true) or store_id=#{storeId} order by id desc")
    List<Map<String, Object>> list(@Param("storeId") Long storeId, @Param("hq") boolean hq);

    @Insert("insert into coupon_template(store_id, scope, name, amount, min_amount, daily_limit, valid_days, status) " +
            "values(#{storeId}, #{scope}, #{name}, #{amount}, #{minAmount}, #{dailyLimit}, #{validDays}, 1)")
    int insert(CouponTemplateDTO dto);

    @Update("update coupon_template set status=#{status} where id=#{id} and ((#{hq}=true) or store_id=#{storeId})")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status,
                     @Param("storeId") Long storeId, @Param("hq") boolean hq);

    @Select("select t.id templateId, t.name, t.scope, t.store_id storeId, s.name storeName, " +
            "t.amount, t.min_amount minAmount, t.status, " +
            "count(c.id) claimed, " +
            "coalesce(sum(c.status='USED'),0) used, " +
            "coalesce(sum(c.status='LOCKED'),0) locked, " +
            "coalesce(sum(c.status='UNUSED' and c.expire_time>now()),0) unused, " +
            "coalesce(sum(c.status='EXPIRED' or (c.status='UNUSED' and c.expire_time<=now())),0) expired " +
            "from coupon_template t " +
            "left join user_coupon c on c.template_id=t.id " +
            "left join store s on s.id=t.store_id " +
            "group by t.id, t.name, t.scope, t.store_id, s.name, t.amount, t.min_amount, t.status " +
            "order by t.id desc")
    List<Map<String, Object>> stats();

    @Select("select c.id, c.user_id userId, u.name userName, c.status, c.code, " +
            "c.order_id orderId, o.number orderNumber, c.receive_time receiveTime, " +
            "c.expire_time expireTime, c.use_time useTime " +
            "from user_coupon c " +
            "left join user u on u.id=c.user_id " +
            "left join orders o on o.id=c.order_id " +
            "where c.template_id=#{templateId} order by c.id desc limit 500")
    List<Map<String, Object>> couponDetails(@Param("templateId") Long templateId);
}
