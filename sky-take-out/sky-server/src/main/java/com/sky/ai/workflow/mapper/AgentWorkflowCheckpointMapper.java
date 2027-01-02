package com.sky.ai.workflow.mapper;

import com.sky.ai.workflow.entity.AgentWorkflowCheckpoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AgentWorkflowCheckpointMapper {
    int insert(AgentWorkflowCheckpoint checkpoint);

    AgentWorkflowCheckpoint latestByRun(@Param("runId") Long runId);

    List<AgentWorkflowCheckpoint> listByRun(@Param("runId") Long runId);
}
