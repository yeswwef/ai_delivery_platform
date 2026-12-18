package com.sky.rider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

/**
 * 配送异常上报
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeliveryException implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Long taskId;
    private Long orderId;
    private Long riderId;
    private String type;
    private String remark;
    private String status;
    private Long handledBy;
    private String handledNote;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime handledAt;
}
