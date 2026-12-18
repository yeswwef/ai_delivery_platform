package com.sky.rider.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

/**
 * 骑手
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Rider implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String phone;
    private String passwordHash;
    private String name;
    private String avatar;
    private Long storeId;
    /** OFFLINE/ONLINE/BUSY */
    private String status;
    private Integer enabled;
    /** PENDING/APPROVED/REJECTED */
    private String healthCertStatus;
    private LocalDate healthCertExpire;
    private Integer trainingPassed;
    private Integer activeTasks;
    private Integer maxConcurrent;
    private BigDecimal balance;
    private Integer tokenVersion;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;
}
