package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 团购下单参数
 */
@Data
public class GroupOrderDTO implements Serializable {

    private Long setmealId;

    private Integer quantity;

    private String remark;
}
