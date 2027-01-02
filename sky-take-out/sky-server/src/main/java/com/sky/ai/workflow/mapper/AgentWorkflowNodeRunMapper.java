package com.sky.ai.workflow.mapper;

import com.sky.ai.workflow.entity.AgentWorkflowNodeRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AgentWorkflowNodeRunMapper {
    int insert(AgentWorkflowNodeRun nodeRun);

    int finish(@Param("id") Long id,
               @Param("status") String status,
               @Param("durationMs") Integer durationMs,
               @Param("error") String error);

    List<AgentWorkflowNodeRun> listByRun(@Param("runId") Long runId);
}
