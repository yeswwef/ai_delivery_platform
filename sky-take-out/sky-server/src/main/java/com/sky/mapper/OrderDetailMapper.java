package com.sky.mapper;

import com.sky.entity.OrderDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrderDetailMapper {

    @Select("select * from order_detail where order_id=#{orderId}")
    java.util.List<com.sky.entity.OrderDetail> detailByOrderId(@org.apache.ibatis.annotations.Param("orderId") Long orderId);
    @Select("select * from order_detail where order_id = #{orderId}")
    List<OrderDetail> getDetailById(Long orderId);
}
