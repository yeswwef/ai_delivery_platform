package com.sky.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface UserCenterMapper {

    @Insert("insert into browse_history(user_id, shop_id, shop_name, shop_image, create_time) " +
            "values(#{userId}, #{shopId}, #{shopName}, #{shopImage}, #{createTime})")
    int addBrowse(@Param("userId") Long userId,
                  @Param("shopId") Long shopId,
                  @Param("shopName") String shopName,
                  @Param("shopImage") String shopImage,
                  @Param("createTime") LocalDateTime createTime);

    @Select("select max(id) as id, shop_id as shopId, max(shop_name) as shopName, max(shop_image) as shopImage, " +
            "max(create_time) as createTime from browse_history where user_id=#{userId} " +
            "group by shop_id order by max(id) desc limit 50")
    List<Map<String, Object>> listBrowse(@Param("userId") Long userId);

    @Select("select id, store_id as storeId, scope, name, amount, min_amount as minAmount, " +
            "daily_limit as dailyLimit, valid_days as validDays from coupon_template " +
            "where status=1 and (scope in ('ALL','PLATFORM') or store_id=#{storeId}) order by amount")
    List<Map<String, Object>> listTemplates(@Param("storeId") Long storeId);

    @Select("select id, store_id as storeId, scope, name, amount, min_amount as minAmount, " +
            "daily_limit as dailyLimit, valid_days as validDays from coupon_template " +
            "where id=#{id} and status=1 and (scope in ('ALL','PLATFORM') or store_id=#{storeId})")
    Map<String, Object> getTemplate(@Param("id") Long id, @Param("storeId") Long storeId);

    @Select("select count(*) from user_coupon where user_id=#{userId} and template_id=#{templateId} " +
            "and receive_date=#{date}")
    int countToday(@Param("userId") Long userId,
                   @Param("templateId") Long templateId,
                   @Param("date") LocalDate date);

    @Insert("insert into user_coupon(user_id, template_id, store_id, scope, code, status, receive_date, receive_time, expire_time) " +
            "values(#{userId}, #{templateId}, #{storeId}, #{scope}, #{code}, 'UNUSED', #{date}, #{receiveTime}, #{expireTime})")
    int insertCoupon(@Param("userId") Long userId,
                     @Param("templateId") Long templateId,
                     @Param("storeId") Long storeId,
                     @Param("scope") String scope,
                     @Param("code") String code,
                     @Param("date") LocalDate date,
                     @Param("receiveTime") LocalDateTime receiveTime,
                     @Param("expireTime") LocalDateTime expireTime);

    @Select("select c.id, c.template_id as templateId, c.store_id as storeId, c.scope as scope, c.code, c.status, " +
            "c.receive_time as receiveTime, c.expire_time as expireTime, t.name, t.amount, t.min_amount as minAmount, " +
            "s.name as storeName " +
            "from user_coupon c join coupon_template t on c.template_id=t.id " +
            "left join store s on c.store_id=s.id " +
            "where c.user_id=#{userId} order by c.id desc limit 100")
    List<Map<String, Object>> listMyCoupons(@Param("userId") Long userId, @Param("storeId") Long storeId);

    @Update("update user_coupon set status='EXPIRED' where user_id=#{userId} and status='UNUSED' " +
            "and expire_time < now()")
    int expireCoupons(@Param("userId") Long userId);

    @Select("select id, level, price, start_time as startTime, end_time as endTime " +
            "from user_membership where user_id=#{userId} and end_time > now() order by id desc limit 1")
    Map<String, Object> activeMembership(@Param("userId") Long userId);

    @Insert("insert into user_membership(user_id, level, price, start_time, end_time, create_time) " +
            "values(#{userId}, #{level}, #{price}, #{startTime}, #{endTime}, #{createTime})")
    int insertMembership(@Param("userId") Long userId,
                         @Param("level") String level,
                         @Param("price") java.math.BigDecimal price,
                         @Param("startTime") LocalDateTime startTime,
                         @Param("endTime") LocalDateTime endTime,
                         @Param("createTime") LocalDateTime createTime);
}
