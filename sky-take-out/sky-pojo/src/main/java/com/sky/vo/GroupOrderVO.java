package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 团购下单结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupOrderVO implements Serializable {

    private Long id;
    private String number;
    private BigDecimal amount;
    private Integer status;
    private Integer payStatus;
    private Integer quantity;
    private Long setmealId;
    private String setmealName;
    private String voucherCode;
    private Long voucherId;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime orderTime;
}
