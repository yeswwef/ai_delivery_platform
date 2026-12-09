-- V18: 统一 ChatMemory 持久化（所有分支共享）
create table if not exists ai_chat_memory (
    id bigint auto_increment primary key,
    conversation_id varchar(64) not null,
    message_type varchar(32) not null,
    content longtext not null,
    metadata_json text null,
    created_at datetime not null default current_timestamp,
    key idx_ai_chat_memory_conv (conversation_id, id)
) engine=InnoDB default charset=utf8mb4;
