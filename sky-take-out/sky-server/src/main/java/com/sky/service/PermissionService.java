package com.sky.service;

import com.sky.entity.RoleDefinition;
import com.sky.mapper.RolePermissionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
public class PermissionService {

    @Autowired
    private RolePermissionMapper rolePermissionMapper;

    public RoleDefinition role(String roleCode) {
        if (roleCode == null || roleCode.isEmpty()) {
            return null;
        }
        return rolePermissionMapper.getRole(roleCode);
    }

    public List<String> permissions(String roleCode) {
        if (roleCode == null || roleCode.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> list = rolePermissionMapper.listPermissions(roleCode);
        return list == null ? Collections.emptyList() : list;
    }

    public boolean hasPermission(String roleCode, String permission) {
        if (permission == null || permission.isEmpty()) {
            return true;
        }
        return permissions(roleCode).contains(permission);
    }
}
