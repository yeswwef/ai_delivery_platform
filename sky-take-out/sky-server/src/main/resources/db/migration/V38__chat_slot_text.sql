-- 会话槽位需要保存上一轮商品 JSON（可能超过 255 字符）
ALTER TABLE ai_chat_slot MODIFY COLUMN slot_value TEXT NULL;
