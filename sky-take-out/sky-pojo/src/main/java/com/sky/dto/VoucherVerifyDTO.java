package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 团购券核销参数
 */
@Data
public class VoucherVerifyDTO implements Serializable {

    private String code;
}
