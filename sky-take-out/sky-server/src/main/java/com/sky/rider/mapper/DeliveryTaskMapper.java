package com.sky.rider.mapper;

import com.sky.rider.entity.DeliveryTask;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface DeliveryTaskMapper {

    @Insert("insert into delivery_task(order_id,order_number,store_id,pickup_addr,pickup_lat,pickup_lng," +
            "drop_addr,drop_lat,drop_lng,customer_name,customer_phone,remark,items_summary,distance_m,eta_minutes," +
            "delivery_fee,status,created_at,updated_at) values(#{orderId},#{orderNumber},#{storeId},#{pickupAddr}," +
            "#{pickupLat},#{pickupLng},#{dropAddr},#{dropLat},#{dropLng},#{customerName},#{customerPhone},#{remark}," +
            "#{itemsSummary},#{distanceM},#{etaMinutes},#{deliveryFee},#{status},now(),now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DeliveryTask task);

    @Select("select * from delivery_task where id=#{id}")
    DeliveryTask getById(Long id);

    @Select("select * from delivery_task where order_id=#{orderId}")
    DeliveryTask getByOrderId(Long orderId);

    @Select("select * from delivery_task where rider_id=#{riderId} order by id desc")
    List<DeliveryTask> listByRider(Long riderId);

    @Select("select * from delivery_task where rider_id=#{riderId} and status in ('ACCEPTED','ARRIVED_STORE','DELIVERING') order by id desc")
    List<DeliveryTask> listActiveByRider(Long riderId);

    @Select("select * from delivery_task where status='PENDING' and store_id=#{storeId} order by created_at asc, id asc")
    List<DeliveryTask> listAvailableByStore(Long storeId);

    @Update("update delivery_task set rider_id=#{riderId}, status='ACCEPTED', accepted_at=now(), updated_at=now() " +
            "where id=#{taskId} and status='PENDING' and rider_id is null")
    int accept(@Param("taskId") Long taskId, @Param("riderId") Long riderId);

    @Update("update delivery_task set status='ARRIVED_STORE', arrived_at=now(), updated_at=now() " +
            "where id=#{taskId} and rider_id=#{riderId} and status='ACCEPTED'")
    int arrive(@Param("taskId") Long taskId, @Param("riderId") Long riderId);

    @Update("update delivery_task set status='DELIVERING', picked_up_at=now(), updated_at=now() " +
            "where id=#{taskId} and rider_id=#{riderId} and status in ('ACCEPTED','ARRIVED_STORE')")
    int pickup(@Param("taskId") Long taskId, @Param("riderId") Long riderId);

    @Update("update delivery_task set status='DELIVERED', delivered_at=now(), updated_at=now() " +
            "where id=#{taskId} and rider_id=#{riderId} and status='DELIVERING'")
    int deliver(@Param("taskId") Long taskId, @Param("riderId") Long riderId);

    /** 商家主动呼叫骑手：只允许 WAIT_CALL → PENDING，并记录呼叫时间。 */
    @Update("update delivery_task set status='PENDING', called_at=now(), updated_at=now() " +
            "where id=#{taskId} and status='WAIT_CALL'")
    int markCalled(@Param("taskId") Long taskId);

    @Update("update delivery_task set status='CANCELLED', cancel_reason=#{reason}, cancelled_at=now(), updated_at=now() " +
            "where order_id=#{orderId} and status in ('WAIT_CALL','PENDING','ACCEPTED','ARRIVED_STORE','DELIVERING')")
    int cancelByOrder(@Param("orderId") Long orderId, @Param("reason") String reason);

    @Update("update delivery_task set status='CANCELLED', cancel_reason=#{reason}, cancelled_at=now(), updated_at=now() " +
            "where id=#{taskId} and status in ('WAIT_CALL','PENDING','ACCEPTED','ARRIVED_STORE','DELIVERING')")
    int cancelById(@Param("taskId") Long taskId, @Param("reason") String reason);

    @Update("update delivery_task set rider_id=#{riderId}, status='ACCEPTED', accepted_at=now(), updated_at=now() " +
            "where id=#{taskId} and status='PENDING'")
    int assignToRider(@Param("taskId") Long taskId, @Param("riderId") Long riderId);

    @Update("update delivery_task set rider_id=null, status='PENDING', accepted_at=null, updated_at=now() " +
            "where id=#{taskId} and status in ('ACCEPTED','ARRIVED_STORE')")
    int unassign(@Param("taskId") Long taskId);

    @Select("<script>select t.id, t.order_id, t.order_number, t.store_id, t.rider_id, t.pickup_addr, t.drop_addr, " +
            "t.distance_m, t.eta_minutes, t.delivery_fee, t.status, " +
            "date_format(t.called_at,'%Y-%m-%d %H:%i:%s') as calledAt, " +
            "date_format(t.accepted_at,'%Y-%m-%d %H:%i:%s') as acceptedAt, " +
            "date_format(t.arrived_at,'%Y-%m-%d %H:%i:%s') as arrivedAt, " +
            "date_format(t.picked_up_at,'%Y-%m-%d %H:%i:%s') as pickedUpAt, " +
            "date_format(t.delivered_at,'%Y-%m-%d %H:%i:%s') as deliveredAt, " +
            "date_format(t.cancelled_at,'%Y-%m-%d %H:%i:%s') as cancelledAt, t.cancel_reason, " +
            "date_format(t.created_at,'%Y-%m-%d %H:%i:%s') as createdAt, r.name as rider_name, r.phone as rider_phone " +
            "from delivery_task t left join rider r on r.id=t.rider_id <where>" +
            "<if test='status != null and status != \"\"'>and t.status=#{status}</if>" +
            "<if test='storeId != null'>and t.store_id=#{storeId}</if>" +
            "<if test='keyword != null and keyword != \"\"'>and (t.order_number like concat('%',#{keyword},'%') or t.pickup_addr like concat('%',#{keyword},'%'))</if>" +
            "</where> order by t.id desc</script>")
    List<Map<String, Object>> pageAdmin(@Param("status") String status, @Param("storeId") Long storeId,
                                        @Param("keyword") String keyword);

    @Select("select count(*) from delivery_task where status in ('WAIT_CALL','PENDING','ACCEPTED','ARRIVED_STORE','DELIVERING')")
    int countActive();
}
