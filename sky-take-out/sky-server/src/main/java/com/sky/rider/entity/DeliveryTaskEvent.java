package com.sky.rider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

/**
 * 配送任务状态事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeliveryTaskEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Long taskId;
    private Long orderId;
    private String event;
    private Long riderId;
    private String payloadJson;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
}
