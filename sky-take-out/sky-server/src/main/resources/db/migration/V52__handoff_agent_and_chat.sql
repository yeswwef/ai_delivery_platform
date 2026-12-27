-- 第二步转人工：客服在线状态 + 人工会话消息能力
alter table handoff_ticket
    add column closed_by bigint null comment '结束操作人员工ID' after closed_at,
    add column close_reason varchar(255) null comment '结束原因' after closed_by;

create table if not exists handoff_agent
(
    id             bigint      not null auto_increment comment '主键',
    employee_id    bigint      not null comment '客服员工ID',
    display_name   varchar(64) null comment '客服展示名',
    status         varchar(16) not null default 'OFFLINE' comment 'ONLINE/OFFLINE',
    active_tickets int         not null default 0 comment '当前接待中数量',
    last_heartbeat datetime    null comment '最后心跳时间',
    created_at     datetime    not null default current_timestamp comment '创建时间',
    updated_at     datetime    not null default current_timestamp on update current_timestamp comment '更新时间',
    primary key (id),
    unique key uk_handoff_agent_employee (employee_id),
    key idx_handoff_agent_status (status, last_heartbeat)
) engine = InnoDB
  default charset = utf8mb4
  comment = '人工客服上线状态';

insert into sys_permission(code, name, type)
values ('handoff:agent', '人工客服会话处理', 'API')
on duplicate key update name = values(name);

insert ignore into sys_role_permission(role_code, perm_code)
values ('PLATFORM_ADMIN', 'handoff:agent');
