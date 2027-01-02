package com.sky.ai.workflow.mapper;

import com.sky.ai.workflow.entity.AgentWorkflowRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AgentWorkflowRunMapper {
    int insert(AgentWorkflowRun run);

    AgentWorkflowRun getById(@Param("id") Long id);

    AgentWorkflowRun getByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);

    int updateProgress(AgentWorkflowRun run);

    int finish(@Param("id") Long id,
               @Param("status") String status,
               @Param("result") String result,
               @Param("stateJson") String stateJson,
               @Param("error") String error);

    int casStatus(@Param("id") Long id,
                  @Param("expectStatus") String expectStatus,
                  @Param("newStatus") String newStatus,
                  @Param("error") String error);

    int casResume(@Param("id") Long id,
                  @Param("userId") Long userId,
                  @Param("expectStatus") String expectStatus,
                  @Param("expectVersion") Integer expectVersion,
                  @Param("newStatus") String newStatus,
                  @Param("error") String error);

    List<AgentWorkflowRun> listByUser(@Param("userId") Long userId, @Param("limit") int limit);

    List<AgentWorkflowRun> listStaleRunning(@Param("before") LocalDateTime before, @Param("limit") int limit);
}
