package com.sky.mapper;

import com.sky.entity.AiConversation;
import com.sky.entity.AiKnowledgeChunk;
import com.sky.entity.AiKnowledgeDoc;
import com.sky.entity.AiMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface AiMapper {

    AiConversation getConversation(@Param("id") Long id, @Param("userId") Long userId, @Param("storeId") Long storeId);

    AiConversation getConversationAnyStore(@Param("id") Long id, @Param("userId") Long userId);

    int updateConversationStore(@Param("id") Long id, @Param("userId") Long userId, @Param("storeId") Long storeId);

    List<Map<String, Object>> listConversations(@Param("userId") Long userId, @Param("storeId") Long storeId);

    void insertConversation(AiConversation conversation);

    void touchConversation(@Param("id") Long id);

    @org.apache.ibatis.annotations.Update("update ai_conversation set mode = #{mode}, handoff_ticket_id = #{handoffTicketId}, " +
            "updated_at = now() where id = #{id}")
    int updateConversationHandoff(@Param("id") Long id, @Param("mode") String mode,
                                  @Param("handoffTicketId") Long handoffTicketId);

    void insertMessage(AiMessage message);

    List<AiMessage> listMessages(@Param("conversationId") Long conversationId);

    List<AiMessage> listMessagesAll(@Param("conversationId") Long conversationId);

    List<AiMessage> listMessagesAfter(@Param("conversationId") Long conversationId,
                                      @Param("afterId") Long afterId,
                                      @Param("limit") int limit);

    void saveSlot(@Param("conversationId") Long conversationId,
                  @Param("slotKey") String slotKey,
                  @Param("slotValue") String slotValue);

    List<Map<String, Object>> listSlots(@Param("conversationId") Long conversationId);

    @org.apache.ibatis.annotations.Delete("delete from ai_chat_slot where conversation_id = #{conversationId} " +
            "and slot_key in ('lastProducts', 'lastStoreId')")
    int clearStoreSlots(@Param("conversationId") Long conversationId);

    List<AiKnowledgeChunk> listChunks();

    void insertDoc(AiKnowledgeDoc doc);

    List<AiKnowledgeDoc> listDocs();

    void deleteDoc(@Param("id") Long id);

    void deleteChunksByDoc(@Param("docId") Long docId);

    void insertChunk(AiKnowledgeChunk chunk);

    List<AiKnowledgeChunk> listChunksByDoc(@Param("docId") Long docId);

    @org.apache.ibatis.annotations.Update("update ai_knowledge_doc set chunk_count = #{count}, updated_at = now() where id = #{id}")
    int updateDocChunkCount(@Param("id") Long id, @Param("count") Integer count);

    int updateDocValidity(@Param("id") Long id,
                          @Param("validFrom") LocalDateTime validFrom,
                          @Param("validTo") LocalDateTime validTo);

    int updateDocChunkValidity(@Param("id") Long id,
                               @Param("validFrom") LocalDateTime validFrom,
                               @Param("validTo") LocalDateTime validTo);

    @org.apache.ibatis.annotations.Update("update ai_knowledge_chunk set embedding = #{embedding}, " +
            "embedding_model = #{model}, content_hash = #{hash}, embedded_at = now() where id = #{id}")
    int updateChunkEmbedding(@Param("id") Long id,
                             @Param("embedding") String embedding,
                             @Param("model") String model,
                             @Param("hash") String hash);

    List<Map<String, Object>> topDishes(@Param("limit") int limit, @Param("storeId") Long storeId);

    List<Map<String, Object>> searchDishes(@Param("keyword") String keyword, @Param("storeId") Long storeId);

    List<Map<String, Object>> topSetmeals(@Param("limit") int limit, @Param("storeId") Long storeId);

    List<Map<String, Object>> cartItems(@Param("userId") Long userId);

    List<Map<String, Object>> cartItemsByStore(@Param("userId") Long userId, @Param("storeId") Long storeId);

    Map<String, Object> latestOrder(@Param("userId") Long userId);

    List<Map<String, Object>> orderItems(@Param("orderId") Long orderId);

    void insertToolCall(@Param("runId") Long runId,
                        @Param("conversationId") Long conversationId,
                        @Param("messageId") Long messageId,
                        @Param("toolName") String toolName,
                        @Param("requestJson") String requestJson,
                        @Param("responseJson") String responseJson,
                        @Param("status") String status,
                        @Param("latencyMs") Integer latencyMs);
}
