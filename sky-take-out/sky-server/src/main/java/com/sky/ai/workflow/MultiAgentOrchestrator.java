package com.sky.ai.workflow;

import com.sky.agent.entity.AgentCollabRun;

import java.util.List;
import java.util.Map;

/**
 * 多 Agent 工作流编排接口。
 *
 * <p>Phase 1 引入：WorkflowHandler / AiServiceImpl / AgentCollabController 只依赖本接口，
 * 具体引擎由 sky.ai.workflow.engine 决定：custom=现有 MultiAgentService，graph=SAA Graph（Phase 3 接入）。</p>
 */
public interface MultiAgentOrchestrator {

    /**
     * 执行一次多 Agent 编排。
     *
     * @param state 统一工作流状态（用户、门店、问题及后续扩展字段）
     * @return 统一的编排结果
     */
    WorkflowResult orchestrate(WorkflowState state);

    /**
     * 兼容旧调用方式的便捷方法，返回结构与原 MultiAgentService.collab 保持一致。
     */
    default Map<String, Object> orchestrate(Long userId, Long storeId, String message) {
        return orchestrate(WorkflowState.builder()
                .userId(userId)
                .storeId(storeId)
                .message(message)
                .build()).toMap();
    }

    /** 查询某个用户的历史协作运行记录。 */
    List<AgentCollabRun> listRuns(Long userId);
}
