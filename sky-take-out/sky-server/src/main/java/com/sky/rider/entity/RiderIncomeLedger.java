package com.sky.rider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

/**
 * 骑手收入流水
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RiderIncomeLedger implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Long riderId;
    private Long taskId;
    private Long orderId;
    private String type;
    private BigDecimal amount;
    private String description;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
}
