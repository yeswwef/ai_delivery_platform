package com.sky.rider.mapper;

import com.sky.rider.entity.RiderIncomeLedger;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface RiderIncomeMapper {

    @Insert("insert ignore into rider_income_ledger(rider_id,task_id,order_id,type,amount,description,created_at) " +
            "values(#{riderId},#{taskId},#{orderId},#{type},#{amount},#{description},now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertIgnore(RiderIncomeLedger ledger);

    @Select("select type, sum(amount) as amount, count(*) as cnt from rider_income_ledger " +
            "where rider_id=#{riderId} and created_at>=#{since} group by type")
    List<Map<String, Object>> summaryByType(@Param("riderId") Long riderId, @Param("since") LocalDateTime since);

    @Select("select * from rider_income_ledger where rider_id=#{riderId} order by id desc")
    List<RiderIncomeLedger> listByRider(Long riderId);

    @Select("select count(distinct task_id) from rider_income_ledger where rider_id=#{riderId} and task_id is not null " +
            "and created_at>=#{since}")
    int deliveredCount(@Param("riderId") Long riderId, @Param("since") LocalDateTime since);

    @Select("select ifnull(sum(amount),0) from rider_income_ledger where rider_id=#{riderId} and created_at>=#{since}")
    BigDecimal sumSince(@Param("riderId") Long riderId, @Param("since") LocalDateTime since);
}
