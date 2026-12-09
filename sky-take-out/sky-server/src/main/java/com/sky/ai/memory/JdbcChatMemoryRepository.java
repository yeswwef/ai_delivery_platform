package com.sky.ai.memory;

import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 统一 ChatMemory 持久化：conversationId 隔离，重启不丢。
 * 只存文本消息，工具调用由 ai_tool_call 另行审计。
 */
@Repository
public class JdbcChatMemoryRepository implements ChatMemoryRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcChatMemoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<String> findConversationIds() {
        return jdbcTemplate.queryForList(
                "select distinct conversation_id from ai_chat_memory", String.class);
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select message_type, content from ai_chat_memory where conversation_id = ? order by id asc",
                conversationId);
        List<Message> messages = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            String type = String.valueOf(row.get("message_type"));
            String text = row.get("content") == null ? "" : String.valueOf(row.get("content"));
            switch (type) {
                case "ASSISTANT":
                    messages.add(new AssistantMessage(text));
                    break;
                case "SYSTEM":
                    messages.add(new SystemMessage(text));
                    break;
                case "USER":
                default:
                    messages.add(new UserMessage(text));
                    break;
            }
        }
        return messages;
    }

    @Override
    @Transactional
    public void saveAll(String conversationId, List<Message> messages) {
        jdbcTemplate.update("delete from ai_chat_memory where conversation_id = ?", conversationId);
        if (messages == null || messages.isEmpty()) {
            return;
        }
        List<Object[]> batch = new ArrayList<>(messages.size());
        for (Message message : messages) {
            String type = message.getMessageType() == null ? "USER" : message.getMessageType().name();
            String text = message.getText() == null ? "" : message.getText();
            batch.add(new Object[]{conversationId, type, text});
        }
        jdbcTemplate.batchUpdate(
                "insert into ai_chat_memory(conversation_id, message_type, content) values (?, ?, ?)",
                batch);
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        jdbcTemplate.update("delete from ai_chat_memory where conversation_id = ?", conversationId);
    }
}
