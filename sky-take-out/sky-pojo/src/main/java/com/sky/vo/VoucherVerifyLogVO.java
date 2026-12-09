package com.sky.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 团购券核销记录
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoucherVerifyLogVO implements Serializable {

    private Long id;
    private Long voucherId;
    private String code;
    private Long setmealId;
    private String setmealName;
    private String orderNumber;
    private String result;
    private String message;
    private String operatorName;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime verifyTime;
}
