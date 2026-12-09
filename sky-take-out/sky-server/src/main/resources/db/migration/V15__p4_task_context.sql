-- P4.2：任务上下文确认、多步计划与真实业务记录
alter table agent_run add column context_json text;

create table if not exists agent_order_urge (
    id bigint not null auto_increment,
    run_id bigint not null,
    order_id bigint not null,
    user_id bigint not null,
    message varchar(255),
    status varchar(16) not null default 'RECORDED',
    created_at datetime not null,
    primary key (id),
    key idx_order (order_id),
    key idx_run (run_id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists agent_refund_request (
    id bigint not null auto_increment,
    run_id bigint not null,
    order_id bigint not null,
    user_id bigint not null,
    amount decimal(10,2) not null,
    reason varchar(255),
    status varchar(16) not null default 'PENDING',
    created_at datetime not null,
    primary key (id),
    key idx_order (order_id),
    key idx_run (run_id)
) engine=InnoDB default charset=utf8mb4;
