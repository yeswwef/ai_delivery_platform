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
}
