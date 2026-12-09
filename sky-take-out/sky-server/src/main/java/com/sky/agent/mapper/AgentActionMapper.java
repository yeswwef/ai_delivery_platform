package com.sky.agent.mapper;

import com.sky.agent.entity.AgentAction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AgentActionMapper {
    int insert(AgentAction action);
    AgentAction findByKey(@Param("key") String key);
    int finish(@Param("id") Long id, @Param("status") String status,
               @Param("responseJson") String responseJson, @Param("error") String error);
    List<AgentAction> listByRun(@Param("runId") Long runId);
}
