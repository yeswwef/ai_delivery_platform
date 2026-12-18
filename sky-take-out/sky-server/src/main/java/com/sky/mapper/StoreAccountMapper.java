package com.sky.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface StoreAccountMapper {

    @Select("select e.id, e.store_id as storeId, e.role_code as roleCode, e.name, e.username, e.phone, e.status, " +
            "s.name as storeName from employee e join store s on s.id = e.store_id " +
            "where e.merchant_id = #{merchantId} order by e.store_id, e.id")
    List<Map<String, Object>> listByMerchant(@Param("merchantId") Long merchantId);

    @Select("select count(*) from store where id = #{storeId} and merchant_id = #{merchantId}")
    int countStore(@Param("storeId") Long storeId, @Param("merchantId") Long merchantId);

    @Select("select count(*) from employee where username = #{username}")
    int countUsername(@Param("username") String username);

    @Insert("insert into employee(merchant_id, store_id, role_code, name, username, password, phone, id_number, sex, status, create_time, update_time) " +
            "values(#{merchantId}, #{storeId}, #{roleCode}, #{name}, #{username}, #{password}, #{phone}, '', '1', 1, now(), now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Map<String, Object> row);

    @Update("update employee set password = #{password}, token_version = token_version + 1, update_time = now() " +
            "where id = #{id} and merchant_id = #{merchantId}")
    int resetPassword(@Param("id") Long id, @Param("merchantId") Long merchantId,
                      @Param("password") String password);

    @Update("update employee set status = #{status}, token_version = token_version + 1, update_time = now() " +
            "where id = #{id} and merchant_id = #{merchantId}")
    int updateStatus(@Param("id") Long id, @Param("merchantId") Long merchantId,
                     @Param("status") Integer status);

    @Update("update employee set role_code = #{roleCode}, token_version = token_version + 1, update_time = now() " +
            "where id = #{id} and merchant_id = #{merchantId} and role_code in ('STORE_MANAGER','STORE_STAFF')")
    int updateRole(@Param("id") Long id, @Param("merchantId") Long merchantId,
                   @Param("roleCode") String roleCode);
}
