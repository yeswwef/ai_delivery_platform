package com.sky.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 人工客服服务范围：无任何记录时为全局客服；否则仅承接命中 merchant_id / store_id 的会话。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HandoffAgentScope {
    private Long id;
    private Long employeeId;
    private Long merchantId;
    private Long storeId;
    private LocalDateTime createdAt;
}
