package com.sky.mapper;

import com.sky.entity.RoleDefinition;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RolePermissionMapper {

    @Select("select code, name, data_scope as dataScope from sys_role where code = #{code}")
    RoleDefinition getRole(String code);

    @Select("select perm_code from sys_role_permission where role_code = #{roleCode}")
    List<String> listPermissions(String roleCode);
}
