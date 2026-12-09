-- P4.1 Agent 执行闭环
create table if not exists agent_run (
    id bigint not null auto_increment,
    run_no varchar(32) not null,
    user_id bigint not null,
    title varchar(200) not null,
    intent varchar(32) not null,
    status varchar(24) not null,
    risk_level varchar(12) not null default 'LOW',
    plan_json text,
    result_summary varchar(500),
    approval_required tinyint not null default 1,
    created_at datetime not null,
    updated_at datetime not null,
    finished_at datetime,
    primary key (id),
    unique key uk_run_no (run_no),
    key idx_user_created (user_id, created_at)
) engine=InnoDB default charset=utf8mb4;

create table if not exists agent_step (
    id bigint not null auto_increment,
    run_id bigint not null,
    step_no int not null,
    tool_name varchar(64) not null,
    title varchar(200) not null,
    args_json text,
    status varchar(24) not null,
    result_json text,
    error_message varchar(500),
    started_at datetime,
    finished_at datetime,
    primary key (id),
    key idx_run (run_id, step_no)
) engine=InnoDB default charset=utf8mb4;

create table if not exists agent_approval (
    id bigint not null auto_increment,
    run_id bigint not null,
    approver_id bigint,
    approver_name varchar(64),
    decision varchar(16) not null,
    comment varchar(500),
    created_at datetime not null,
    primary key (id),
    key idx_run (run_id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists agent_event (
    id bigint not null auto_increment,
    run_id bigint not null,
    event_type varchar(32) not null,
    message varchar(500) not null,
    created_at datetime not null,
    primary key (id),
    key idx_run (run_id, created_at)
) engine=InnoDB default charset=utf8mb4;
