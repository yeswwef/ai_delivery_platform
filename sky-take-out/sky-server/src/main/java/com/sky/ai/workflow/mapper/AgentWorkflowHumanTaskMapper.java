package com.sky.ai.workflow.mapper;

import com.sky.ai.workflow.entity.AgentWorkflowHumanTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AgentWorkflowHumanTaskMapper {
    int insert(AgentWorkflowHumanTask task);

    AgentWorkflowHumanTask getById(@Param("id") Long id);

    AgentWorkflowHumanTask getPendingByRun(@Param("runId") Long runId);

    int updateStatus(@Param("id") Long id,
                     @Param("status") String status,
                     @Param("approverId") Long approverId,
                     @Param("responseJson") String responseJson);

    List<AgentWorkflowHumanTask> listByRun(@Param("runId") Long runId);

    List<AgentWorkflowHumanTask> listPending(@Param("limit") int limit);
}
