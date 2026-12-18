package com.sky.rider.mapper;

import com.sky.rider.entity.DeliveryException;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface DeliveryExceptionMapper {

    @Insert("insert into delivery_exception(task_id,order_id,rider_id,type,remark,status,created_at) " +
            "values(#{taskId},#{orderId},#{riderId},#{type},#{remark},#{status},now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DeliveryException exception);

    @Select("select * from delivery_exception where rider_id=#{riderId} order by id desc")
    List<DeliveryException> listByRider(Long riderId);

    @Select("select e.*, t.order_number, r.name as rider_name from delivery_exception e " +
            "left join delivery_task t on t.id=e.task_id left join rider r on r.id=e.rider_id " +
            "order by e.id desc")
    List<Map<String, Object>> listAll();

    @Select("<script>select e.*, t.order_number, r.name as rider_name from delivery_exception e " +
            "left join delivery_task t on t.id=e.task_id left join rider r on r.id=e.rider_id <where>" +
            "<if test='status != null and status != \"\"'>and e.status=#{status}</if>" +
            "</where> order by e.id desc</script>")
    List<Map<String, Object>> pageAdmin(@Param("status") String status);
}
