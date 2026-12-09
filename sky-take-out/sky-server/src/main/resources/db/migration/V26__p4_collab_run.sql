-- P4.4 多智能体协作运行记录
create table if not exists agent_collab_run (
    id bigint primary key auto_increment,
    user_id bigint not null,
    message text not null,
    plan_json text,
    trace_json mediumtext,
    result text,
    status varchar(20) not null default 'RUNNING',
    created_at datetime not null default current_timestamp,
    key idx_collab_user (user_id, created_at)
) engine=InnoDB default charset=utf8mb4;
