package com.sky.dto;

import lombok.Data;

@Data
public class UserPasswordChangeDTO {
    private String oldPassword;
    private String newPassword;
}
