package com.sky.entity;

import lombok.Data;

import java.io.Serializable;

@Data
public class RoleDefinition implements Serializable {
    private String code;
    private String name;
    private String dataScope;
}
