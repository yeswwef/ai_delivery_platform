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
 * 团购券视图
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoucherVO implements Serializable {

    private Long id;
    private String code;
    private Long setmealId;
    private String setmealName;
    private String image;
    private String description;
    private BigDecimal amount;
    private Integer quantity;
    private Long orderId;
    private String orderNumber;
    private String status;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime validStart;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime validEnd;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime usedAt;
    private String qrCode;
    private String message;
}
