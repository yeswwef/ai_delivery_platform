package com.sky.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 商家 Copilot 只读查询。所有数字均来自确定性 SQL，不经过模型生成。
 */
@Mapper
public interface CopilotMapper {

    @Select("<script>select count(*) orderCount, " +
            "coalesce(sum(case when status=5 then 1 else 0 end),0) validOrderCount, " +
            "coalesce(sum(case when status=5 then amount else 0 end),0) gmv, " +
            "coalesce(sum(case when status=6 then 1 else 0 end),0) cancelledCount, " +
            "coalesce(sum(case when status=1 then 1 else 0 end),0) waitingPayment, " +
            "coalesce(sum(case when status=2 then 1 else 0 end),0) waitingAccept, " +
            "coalesce(sum(case when status=3 then 1 else 0 end),0) accepted, " +
            "coalesce(sum(case when status=4 then 1 else 0 end),0) delivering " +
            "from orders where order_time &gt;= #{begin} and order_time &lt;= #{end} " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if></script>")
    Map<String, Object> orderSummary(@Param("storeIds") List<Long> storeIds,
                                     @Param("begin") LocalDateTime begin,
                                     @Param("end") LocalDateTime end);

    @Select("<script>select d.id, d.name, d.category_id categoryId, c.name categoryName, d.price, d.cost_price costPrice, d.status, " +
            "coalesce(sum(case when o.status=5 then od.number else 0 end),0) sales " +
            "from dish d " +
            "left join category c on c.id = d.category_id " +
            "left join order_detail od on od.dish_id = d.id " +
            "left join orders o on o.id = od.order_id and o.order_time &gt;= #{begin} and o.order_time &lt;= #{end} " +
            "<if test='storeIds != null'> and o.store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if> " +
            "where 1=1 " +
            "<if test='storeIds != null'> and d.store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if> " +
            "group by d.id, d.name, d.category_id, c.name, d.price, d.cost_price, d.status " +
            "order by sales desc, d.id asc</script>")
    List<Map<String, Object>> dishSales(@Param("storeIds") List<Long> storeIds,
                                        @Param("begin") LocalDateTime begin,
                                        @Param("end") LocalDateTime end);

    @Select("<script>select count(*) total, " +
            "round(coalesce(avg(star),0),2) avgStar, " +
            "coalesce(sum(star &gt;= 4),0) goodCount, " +
            "coalesce(sum(star &lt;= 2),0) badCount " +
            "from review where status='APPROVED' " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if></script>")
    Map<String, Object> reviewStats(@Param("storeIds") List<Long> storeIds);

    @Select("<script>select tags_json tagsJson from review where status='APPROVED' and star &lt;= 2 " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if> " +
            "order by id desc limit 200</script>")
    List<String> badReviewTags(@Param("storeIds") List<Long> storeIds);

    @Select("<script>select id, star, content, tags_json tagsJson, created_at createdAt from review " +
            "where status='APPROVED' and star &lt;= 2 " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if> " +
            "order by id desc limit 5</script>")
    List<Map<String, Object>> recentBadReviews(@Param("storeIds") List<Long> storeIds);

    @Select("<script>select id, store_id storeId, scope, name, amount, min_amount minAmount, " +
            "daily_limit dailyLimit, valid_days validDays, status from coupon_template where status=1 " +
            "<if test='storeIds != null'> and (scope &lt;&gt; 'STORE' or store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach>)</if> " +
            "order by id desc</script>")
    List<Map<String, Object>> activeCouponTemplates(@Param("storeIds") List<Long> storeIds);

    @Select("<script>select coalesce(sum(case when status=1 then 1 else 0 end),0) onSale, " +
            "coalesce(sum(case when status=0 then 1 else 0 end),0) offSale from dish where 1=1 " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if></script>")
    Map<String, Object> dishCounts(@Param("storeIds") List<Long> storeIds);

    @Select("<script>select coalesce(sum(case when status=1 then 1 else 0 end),0) onSale, " +
            "coalesce(sum(case when status=0 then 1 else 0 end),0) offSale from setmeal where 1=1 " +
            "<if test='storeIds != null'> and store_id in " +
            "<foreach collection='storeIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach></if></script>")
    Map<String, Object> setmealCounts(@Param("storeIds") List<Long> storeIds);
}
