package com.sky.mapper;

import com.sky.entity.Employee;
import com.sky.entity.HandoffAgentScope;
import com.sky.entity.Merchant;
import com.sky.entity.Store;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface HandoffAgentScopeMapper {

    String COLS = "id, employee_id as employeeId, merchant_id as merchantId, " +
            "store_id as storeId, created_at as createdAt";

    @Select("select " + COLS + " from handoff_agent_scope order by employee_id asc, id asc")
    List<HandoffAgentScope> listAll();

    @Select("select " + COLS + " from handoff_agent_scope where employee_id = #{employeeId} order by id asc")
    List<HandoffAgentScope> listByEmployee(@Param("employeeId") Long employeeId);

    @Delete("delete from handoff_agent_scope where employee_id = #{employeeId}")
    int deleteByEmployee(@Param("employeeId") Long employeeId);

    @Insert("insert into handoff_agent_scope (employee_id, merchant_id, store_id, created_at) " +
            "values (#{employeeId}, #{merchantId}, #{storeId}, now())")
    int insert(HandoffAgentScope scope);

    @Select("select e.* from employee e where e.status = 1 and exists (" +
            "select 1 from sys_role_permission rp where rp.role_code = e.role_code and rp.perm_code = 'handoff:agent') " +
            "order by e.id asc")
    List<Employee> listHandoffEmployees();

    @Select("select * from merchant order by id asc")
    List<Merchant> listMerchants();

    @Select("select * from store order by id asc")
    List<Store> listStores();
}
