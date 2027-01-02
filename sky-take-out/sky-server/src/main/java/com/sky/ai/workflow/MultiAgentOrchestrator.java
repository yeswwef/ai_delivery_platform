package com.sky.ai.workflow;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.exception.BaseException;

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

    /**
     * 从最近 checkpoint 恢复一个已暂停或失败的工作流运行。
     *
     * @param runId          工作流运行 ID
     * @param userId         当前登录用户（用于归属校验）
     * @param expectedVersion 可选期望版本（If-Match 语义）；为空时只做状态 CAS
     */
    default WorkflowResult resume(Long runId, Long userId, Integer expectedVersion) {
        throw new BaseException("当前工作流引擎不支持工作流恢复，请使用 graph 引擎");
    }

    /** 查询某个用户的历史协作运行记录。 */
    List<AgentCollabRun> listRuns(Long userId);
}
