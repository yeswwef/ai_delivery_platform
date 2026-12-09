package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 团购支付参数
 */
@Data
public class GroupPayDTO implements Serializable {

    private String orderNumber;
}
