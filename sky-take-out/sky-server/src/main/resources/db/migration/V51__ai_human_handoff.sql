-- 第一步真转人工：会话人工模式 + 人工工单
alter table ai_conversation
    add column mode varchar(20) not null default 'AI' comment 'AI/HUMAN_WAITING/HUMAN_ACTIVE' after store_id,
    add column handoff_ticket_id bigint null comment '当前人工工单' after mode,
    add column last_message_at datetime null comment '最后消息时间' after handoff_ticket_id;

alter table ai_message
    add column sender_id bigint null comment '人工客服员工ID' after role;

create table if not exists handoff_ticket
(
    id              bigint       not null auto_increment comment '主键',
    conversation_id bigint       not null comment 'AI 会话ID',
    user_id         bigint       not null comment '用户ID',
    store_id        bigint       null comment '门店ID',
    status          varchar(16)  not null default 'WAITING' comment 'WAITING/ACTIVE/CLOSED',
    trigger_type    varchar(32)  not null comment 'USER_KEYWORD/AI_BOUNDARY/VERIFY_FAILED/WORKFLOW_FAILED/USER_REQUEST',
    trigger_reason  varchar(500) null comment '触发原因',
    agent_id        bigint       null comment '客服员工ID',
    assigned_at     datetime     null comment '接入时间',
    closed_at       datetime     null comment '结束时间',
    created_at      datetime     not null default current_timestamp comment '创建时间',
    updated_at      datetime     not null default current_timestamp on update current_timestamp comment '更新时间',
    primary key (id),
    key idx_handoff_conversation (conversation_id),
    key idx_handoff_status (status, created_at),
    key idx_handoff_user (user_id)
) engine = InnoDB
  default charset = utf8mb4
  comment = 'AI 转人工工单';
