package com.sky.agent.mapper;

import com.sky.agent.entity.AgentCollabRun;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AgentCollabMapper {

    @Insert("insert into agent_collab_run(user_id,message,status,created_at) values(#{userId},#{message},#{status},now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentCollabRun run);

    @Update("update agent_collab_run set plan_json=#{planJson},trace_json=#{traceJson},result=#{result},status=#{status} where id=#{id}")
    int update(AgentCollabRun run);

    @Select("select id,user_id as userId,message,plan_json as planJson,trace_json as traceJson,result,status,created_at as createdAt "
            + "from agent_collab_run where user_id=#{userId} order by id desc limit 20")
    List<AgentCollabRun> list(@Param("userId") Long userId);

    @Select("select id,user_id as userId,message,plan_json as planJson,trace_json as traceJson,result,status,created_at as createdAt "
            + "from agent_collab_run where id=#{id} and user_id=#{userId}")
    AgentCollabRun get(@Param("id") Long id, @Param("userId") Long userId);
}
