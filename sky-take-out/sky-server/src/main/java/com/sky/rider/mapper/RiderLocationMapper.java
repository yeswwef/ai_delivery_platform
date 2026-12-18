package com.sky.rider.mapper;

import com.sky.rider.entity.RiderLocation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RiderLocationMapper {

    @Insert("insert into rider_location(rider_id,lat,lng,updated_at) values(#{riderId},#{lat},#{lng},now()) " +
            "on duplicate key update lat=values(lat), lng=values(lng), updated_at=now()")
    int upsert(RiderLocation location);

    @Select("select * from rider_location where rider_id=#{riderId}")
    RiderLocation getByRiderId(Long riderId);
}
