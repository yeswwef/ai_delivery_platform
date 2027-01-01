package com.sky.ai.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一的工作流状态。
 *
 * <p>Phase 1 当前由 custom 引擎使用 userId/storeId/message；其余字段为 Phase 3~5 的图编排、
 * checkpoint、HITL 预留，避免后续再改接口签名。</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkflowState {

    /** 调用主体用户 ID。 */
    private Long userId;
    /** 门店 ID；未指定时与原逻辑一样允许为空，由服务层决定默认。 */
    private Long storeId;
    /** 用户原始问题。 */
    private String message;
    /** 会话或工作流运行上下文 ID（预留）。 */
    private String conversationId;
    /** 工作流运行 ID（Phase 4 checkpoint 使用）。 */
    private String runId;
    /** 链路追踪 ID（Phase 6 可观测使用）。 */
    private String traceId;

    /** Planner 产出的计划文本。 */
    private String plan;
    /** 各专家执行明细。 */
    @Builder.Default
    private List<Map<String, Object>> agents = new ArrayList<>();
    /** 最终回答。 */
    private String result;
    /** SUCCEEDED / DEGRADED 等状态。 */
    private String status;
    private Boolean degraded;
    private Integer successCount;
    private Integer failedCount;
    private Integer attempts;

    /** 是否需要人工介入（Phase 5 HITL）。 */
    @Builder.Default
    private Boolean needHuman = Boolean.FALSE;
    /** 人工任务 ID（Phase 5 HITL）。 */
    private Long humanTaskId;
    /** 失败或降级原因（预留）。 */
    private String error;

    /** 其他扩展信息（预留）。 */
    @Builder.Default
    private Map<String, Object> metadata = new LinkedHashMap<>();
}
