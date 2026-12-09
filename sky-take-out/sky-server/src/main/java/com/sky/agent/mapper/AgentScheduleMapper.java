package com.sky.agent.mapper;

import com.sky.agent.entity.AgentSchedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AgentScheduleMapper {

    int insert(AgentSchedule schedule);

    List<AgentSchedule> listByUser(@Param("userId") Long userId);

    List<AgentSchedule> listDue(@Param("now") LocalDateTime now);

    int updateAfterRun(@Param("id") Long id,
                       @Param("lastRunId") Long lastRunId,
                       @Param("nextRunAt") LocalDateTime nextRunAt);

    int cancel(@Param("id") Long id, @Param("userId") Long userId);
}
