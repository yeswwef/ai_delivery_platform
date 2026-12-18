package com.sky.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * 商家 AI 参谋对话会话/消息/运行记录。
 */
@Mapper
public interface CopilotChatMapper {

    @Insert("insert into copilot_conversation(employee_id, store_id, days, title, constraints_json, created_at, updated_at) " +
            "values(#{employeeId}, #{storeId}, #{days}, #{title}, #{constraintsJson}, now(), now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertConversation(Map<String, Object> params);

    @Update("<script>update copilot_conversation set days=#{days}, constraints_json=#{constraintsJson}, " +
            "<if test='title != null'>title=#{title},</if> updated_at=now() " +
            "where id=#{id} and employee_id=#{employeeId}</script>")
    int updateConversation(Map<String, Object> params);

    @Select("select id, employee_id employeeId, store_id storeId, days, title, constraints_json constraintsJson, " +
            "created_at createdAt, updated_at updatedAt from copilot_conversation " +
            "where id=#{id} and employee_id=#{employeeId}")
    Map<String, Object> getConversation(@Param("id") Long id, @Param("employeeId") Long employeeId);

    @Select("select id, employee_id employeeId, store_id storeId, days, title, constraints_json constraintsJson, " +
            "created_at createdAt, updated_at updatedAt from copilot_conversation " +
            "where employee_id=#{employeeId} order by updated_at desc, id desc limit 20")
    List<Map<String, Object>> listConversations(@Param("employeeId") Long employeeId);

    @Insert("insert into copilot_message(conversation_id, role, content, meta_json, created_at) " +
            "values(#{conversationId}, #{role}, #{content}, #{metaJson}, now())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertMessage(Map<String, Object> params);

    @Select("select id, role, content, meta_json metaJson, created_at createdAt from copilot_message " +
            "where conversation_id=#{conversationId} order by id desc limit #{limit}")
    List<Map<String, Object>> recentMessages(@Param("conversationId") Long conversationId,
                                             @Param("limit") int limit);

    @Select("select id, role, content, meta_json metaJson, created_at createdAt from copilot_message " +
            "where conversation_id=#{conversationId} order by id asc limit #{limit}")
    List<Map<String, Object>> listMessages(@Param("conversationId") Long conversationId,
                                           @Param("limit") int limit);

    @Insert("insert into copilot_run(conversation_id, employee_id, store_id, days, question, data_fields, " +
            "llm_used, latency_ms, error_msg, created_at) " +
            "values(#{conversationId}, #{employeeId}, #{storeId}, #{days}, #{question}, #{dataFields}, " +
            "#{llmUsed}, #{latencyMs}, #{errorMsg}, now())")
    int insertRun(Map<String, Object> params);
}
