package com.sky.rider.mapper;

import com.sky.rider.entity.DeliveryTaskEvent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DeliveryTaskEventMapper {

    @Insert("insert into delivery_task_event(task_id,order_id,event,rider_id,payload_json,created_at) " +
            "values(#{taskId},#{orderId},#{event},#{riderId},#{payloadJson},now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DeliveryTaskEvent event);

    @Select("select * from delivery_task_event where task_id=#{taskId} order by id asc")
    List<DeliveryTaskEvent> listByTask(Long taskId);
}
