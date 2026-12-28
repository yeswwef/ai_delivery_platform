package com.sky.mapper;

import com.sky.dto.GoodsSalesDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface ReportMapper {
    //获取营业额
    Double report(Map map);

    //获取用户数量
    Integer getStatistics(Map map);
    //获取订单
    Integer orderStatistics(Map map);
    //获取菜品信息
    List<GoodsSalesDTO> getSalesTop(@Param("begin") LocalDateTime begin, @Param("end") LocalDateTime end, @Param("storeIds") List<Long> storeIds);

}
