package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeLoginVO implements Serializable {

    private Long id;

    private String userName;

    private String name;

    private Long merchantId;

    private Long storeId;

    private String storeName;

    private String roleCode;

    private String dataScope;

    private java.util.List<String> permissions;

    private String token;

    /** 登录后前端应进入的入口：平台端 /platform/ 或商户端 /#/dashboard */
    private String homePath;

}
