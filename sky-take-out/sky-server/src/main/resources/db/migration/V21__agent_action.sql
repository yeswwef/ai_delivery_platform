-- V21: unified agent action with idempotency and audit
create table if not exists agent_action (
    id bigint auto_increment primary key,
    run_id bigint not null,
    step_no int not null,
    action_type varchar(32) not null,
    target_type varchar(32) null,
    target_id bigint null,
    idempotency_key varchar(96) not null,
    status varchar(16) not null,
    request_json text null,
    response_json text null,
    error varchar(500) null,
    operator varchar(64) null,
    created_at datetime not null default current_timestamp,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    unique key uk_agent_action_key (idempotency_key),
    key idx_agent_action_run (run_id)
) engine=InnoDB default charset=utf8mb4;
