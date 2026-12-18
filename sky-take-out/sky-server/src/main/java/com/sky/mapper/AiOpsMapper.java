package com.sky.mapper;

import com.sky.entity.AiRun;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface AiOpsMapper {

    void insertRun(AiRun run);

    List<Map<String, Object>> listRuns(@Param("limit") int limit);

    Map<String, Object> getRun(@Param("id") Long id);

    List<Map<String, Object>> listToolsByRun(@Param("runId") Long runId);

    Map<String, Object> overview();

    List<Map<String, Object>> listEvalCases(@Param("split") String split);

    void insertEvalRun(@Param("runNo") String runNo,
                       @Param("total") int total,
                       @Param("passed") int passed,
                       @Param("score") double score,
                       @Param("detailJson") String detailJson);

    List<Map<String, Object>> listEvalRuns(@Param("limit") int limit);

    void insertFeedback(@Param("runId") Long runId,
                        @Param("conversationId") Long conversationId,
                        @Param("messageId") Long messageId,
                        @Param("userId") Long userId,
                        @Param("rating") String rating,
                        @Param("comment") String comment);

    List<Map<String, Object>> listFeedback(@Param("limit") int limit);

    Map<String, Object> getFeedback(@Param("id") Long id);

    String getQuestionByRunId(@Param("runId") Long runId);

    void insertEvalCaseFromFeedback(@Param("caseKey") String caseKey,
                                    @Param("question") String question,
                                    @Param("expectedIntent") String expectedIntent,
                                    @Param("expectedTool") String expectedTool);

    @Delete("delete from ai_chat_slot where conversation_id in (select id from ai_conversation where user_id = #{userId})")
    void deleteEvalSlots(@Param("userId") Long userId);

    @Delete("delete from ai_message where conversation_id in (select id from ai_conversation where user_id = #{userId})")
    void deleteEvalMessages(@Param("userId") Long userId);

    @Delete("delete from ai_run where user_id = #{userId}")
    void deleteEvalRuns(@Param("userId") Long userId);

    @Delete("delete from ai_conversation where user_id = #{userId}")
    void deleteEvalConversations(@Param("userId") Long userId);
}
