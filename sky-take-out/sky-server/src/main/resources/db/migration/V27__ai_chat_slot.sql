-- V27: 会话结构化槽位，补足 ChatMemory 只有文本的不足
create table if not exists ai_chat_slot (
    conversation_id bigint not null,
    slot_key varchar(32) not null,
    slot_value varchar(255) not null,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    primary key (conversation_id, slot_key)
);
