package com.sky.mapper;

import com.sky.entity.AuditLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AuditLogMapper {

    @Insert("insert into audit_log(employee_id, merchant_id, store_id, action, resource, resource_id, result, ip, user_agent, trace_id, detail_json) " +
            "values(#{employeeId}, #{merchantId}, #{storeId}, #{action}, #{resource}, #{resourceId}, #{result}, #{ip}, #{userAgent}, #{traceId}, #{detailJson})")
    int insert(AuditLog log);

    @Select("select * from audit_log order by id desc limit 100")
    java.util.List<AuditLog> listRecent();

    @Select("<script>" +
            "select a.*, e.name operatorName, s.name storeName " +
            "from audit_log a left join employee e on e.id=a.employee_id " +
            "left join store s on s.id=a.store_id " +
            "<where>" +
            "<if test='operator != null and operator != \"\"'> and e.name like concat('%',#{operator},'%')</if>" +
            "<if test='action != null and action != \"\"'> and a.action like concat('%',#{action},'%')</if>" +
            "<if test='result != null and result != \"\"'> and a.result=#{result}</if>" +
            "<if test='storeId != null'> and a.store_id=#{storeId}</if>" +
            "<if test='beginTime != null'> and a.created_at &gt;= #{beginTime}</if>" +
            "<if test='endTime != null'> and a.created_at &lt;= #{endTime}</if>" +
            "</where> order by a.id desc" +
            "</script>")
    com.github.pagehelper.Page<AuditLog> pageQuery(
            @org.apache.ibatis.annotations.Param("operator") String operator,
            @org.apache.ibatis.annotations.Param("action") String action,
            @org.apache.ibatis.annotations.Param("result") String result,
            @org.apache.ibatis.annotations.Param("storeId") Long storeId,
            @org.apache.ibatis.annotations.Param("beginTime") java.time.LocalDateTime beginTime,
            @org.apache.ibatis.annotations.Param("endTime") java.time.LocalDateTime endTime);
}
