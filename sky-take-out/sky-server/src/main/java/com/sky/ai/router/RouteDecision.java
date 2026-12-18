package com.sky.ai.router;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Router 的一次结构化判断。Step 2 只写影子记录，不参与执行。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteDecision {

    /** DIRECT / RAG / TOOL / WORKFLOW / CLARIFY / HANDOFF */
    private String route;

    /** 业务意图，沿用现有 intent 标签 */
    private String intent;

    /** 0~1 */
    private double confidence;

    /** 可读的判断原因 */
    private String reason;

    /** 预留：订单号/门店/人数等槽位 */
    private Map<String, Object> slots;
}
