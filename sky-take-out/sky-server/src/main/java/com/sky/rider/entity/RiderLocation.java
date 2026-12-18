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
 * 骑手最新位置（GCJ-02）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RiderLocation implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long riderId;
    private BigDecimal lat;
    private BigDecimal lng;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;
}
