package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class UserPasswordLoginDTO implements Serializable {

    private String username;

    private String password;

    private String captchaKey;

    private String captchaCode;
}
