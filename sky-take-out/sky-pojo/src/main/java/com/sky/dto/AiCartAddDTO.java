package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 确认加购请求。价格不信任前端，以数据库为准。
 */
@Data
public class AiCartAddDTO implements Serializable {
    private Long storeId;
    private Long dishId;
    private Long setmealId;
    private Integer quantity;
}
