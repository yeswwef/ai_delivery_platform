package com.sky.rider.mapper;

import com.sky.rider.entity.Rider;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface RiderMapper {

    @Select("select * from rider where id=#{id}")
    Rider getById(Long id);

    @Select("select * from rider where phone=#{phone}")
    Rider getByPhone(String phone);

    @Insert("insert into rider(phone,password_hash,name,avatar,store_id,status,enabled,health_cert_status," +
            "health_cert_expire,training_passed,active_tasks,max_concurrent,balance,token_version) " +
            "values(#{phone},#{passwordHash},#{name},#{avatar},#{storeId},#{status},#{enabled},#{healthCertStatus}," +
            "#{healthCertExpire},#{trainingPassed},#{activeTasks},#{maxConcurrent},#{balance},#{tokenVersion})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Rider rider);

    @Update("update rider set status=#{status}, updated_at=now() where id=#{id}")
    int updateStatus(@Param("id") Long id, @Param("status") String status);

    @Update("update rider set active_tasks=active_tasks+1, status=#{nextStatus}, updated_at=now() " +
            "where id=#{id} and enabled=1 and status in ('ONLINE','BUSY') and active_tasks < max_concurrent")
    int increaseActiveTasks(@Param("id") Long id, @Param("nextStatus") String nextStatus);

    @Update("update rider set active_tasks=case when active_tasks>0 then active_tasks-1 else 0 end, " +
            "status=case when active_tasks<=1 and #{nextOffline} = 0 and status<> 'OFFLINE' then 'ONLINE' else status end, " +
            "updated_at=now() where id=#{id}")
    int decreaseActiveTasks(@Param("id") Long id, @Param("nextOffline") int nextOffline);

    @Update("update rider set balance = balance + #{amount}, updated_at=now() where id=#{id}")
    int addBalance(@Param("id") Long id, @Param("amount") BigDecimal amount);

    @Select("select * from rider where store_id=#{storeId} and enabled=1 and status in ('ONLINE','BUSY') " +
            "order by active_tasks asc, id asc")
    List<Rider> listOnlineByStore(@Param("storeId") Long storeId);

    @Select("<script>select * from rider <where>" +
            "<if test='keyword != null and keyword != \"\"'>and (name like concat('%',#{keyword},'%') or phone like concat('%',#{keyword},'%'))</if>" +
            "<if test='status != null and status != \"\"'>and status=#{status}</if>" +
            "<if test='storeId != null'>and store_id=#{storeId}</if>" +
            "</where> order by id desc</script>")
    List<Rider> listForAdmin(@Param("keyword") String keyword, @Param("status") String status,
                             @Param("storeId") Long storeId);

    @Update("update rider set health_cert_status='APPROVED', enabled=1, updated_at=now() where id=#{id}")
    int approve(Long id);

    @Update("update rider set health_cert_status='REJECTED', enabled=0, status='OFFLINE', token_version=token_version+1, updated_at=now() where id=#{id}")
    int reject(Long id);

    @Update("update rider set enabled=0, status='OFFLINE', token_version=token_version+1, updated_at=now() where id=#{id}")
    int disable(Long id);

    @Update("update rider set token_version=token_version+1, updated_at=now() where id=#{id}")
    int bumpTokenVersion(Long id);
}
