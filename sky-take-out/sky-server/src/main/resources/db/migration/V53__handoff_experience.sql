-- 第三步人工客服体验优化：排队统计、转接、超时提醒/自动关闭、评价、历史查询
alter table handoff_ticket
    add column last_user_message_at datetime null comment '最后用户消息时间' after closed_by,
    add column last_agent_message_at datetime null comment '最后客服消息时间' after last_user_message_at,
    add column awaiting_role varchar(10) null comment '当前等待方 AGENT/USER' after last_agent_message_at,
    add column awaiting_since datetime null comment '当前等待开始时间' after awaiting_role,
    add column agent_reminded_at datetime null comment '客服超时提醒时间' after awaiting_since,
    add column user_reminded_at datetime null comment '用户超时提醒时间' after agent_reminded_at,
    add column rating varchar(20) null comment 'SATISFIED/UNSATISFIED' after user_reminded_at,
    add column rating_comment varchar(255) null comment '评价备注' after rating,
    add column rated_at datetime null comment '评价时间' after rating_comment;

alter table handoff_ticket
    add index idx_handoff_timeout (status, awaiting_role, awaiting_since),
    add index idx_handoff_rating (status, rating);

update handoff_ticket
set awaiting_role = 'AGENT', awaiting_since = ifnull(assigned_at, updated_at)
where status = 'ACTIVE' and awaiting_since is null;
