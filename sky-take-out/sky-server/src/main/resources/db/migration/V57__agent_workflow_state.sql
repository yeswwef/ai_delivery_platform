-- Phase 4：多 Agent 工作流状态持久化（运行、节点检查点、节点执行记录、人工任务）
create table if not exists agent_workflow_run
(
    id                  bigint       not null auto_increment comment '主键',
    user_id             bigint       not null comment '发起用户ID',
    store_id            bigint       null comment '门店ID',
    conversation_id     varchar(64)  null comment 'AI 会话ID',
    agent_collab_run_id bigint       null comment '兼容旧 agent_collab_run 主键',
    message             text         not null comment '用户原始问题',
    status              varchar(24)  not null default 'RUNNING' comment 'PENDING/RUNNING/PAUSED_HUMAN/SUCCEEDED/DEGRADED/FAILED/CANCELLED',
    current_node        varchar(64)  null comment '最近完成节点',
    iterations          int          not null default 0 comment '状态图迭代次数',
    plan_json           text         null comment '规划输出',
    state_json          longtext     null comment '最近一次状态快照',
    result              longtext     null comment '最终答案',
    trace_id            varchar(64)  null comment '链路追踪ID',
    error               text         null comment '失败原因',
    version             int          not null default 0 comment '乐观锁版本',
    created_at          datetime     not null default current_timestamp comment '创建时间',
    updated_at          datetime     not null default current_timestamp on update current_timestamp comment '更新时间',
    finished_at         datetime     null comment '结束时间',
    primary key (id),
    key idx_wf_run_user (user_id, created_at),
    key idx_wf_run_status (status, updated_at),
    key idx_wf_run_collab (agent_collab_run_id)
) engine = InnoDB
  default charset = utf8mb4
  comment = '多Agent工作流运行记录';

create table if not exists agent_workflow_checkpoint
(
    id         bigint      not null auto_increment comment '主键',
    run_id     bigint      not null comment '工作流运行ID',
    node_name  varchar(64) not null comment '节点名称',
    state_json longtext    not null comment '节点完成后完整状态快照',
    version    int         not null comment '同一运行的检查点序号',
    created_at datetime    not null default current_timestamp comment '创建时间',
    primary key (id),
    unique key uk_wf_ckpt_run_version (run_id, version),
    key idx_wf_ckpt_run (run_id, id)
) engine = InnoDB
  default charset = utf8mb4
  comment = '多Agent工作流节点检查点';

create table if not exists agent_workflow_node_run
(
    id          bigint      not null auto_increment comment '主键',
    run_id      bigint      not null comment '工作流运行ID',
    node_name   varchar(64) not null comment '节点名称',
    attempt     int         not null default 1 comment '节点尝试次数',
    status      varchar(16) not null default 'RUNNING' comment 'RUNNING/SUCCESS/FAILED/SKIPPED',
    started_at  datetime    not null default current_timestamp comment '开始时间',
    finished_at datetime    null comment '结束时间',
    duration_ms int         null comment '耗时毫秒',
    error       text        null comment '错误信息',
    created_at  datetime    not null default current_timestamp comment '创建时间',
    updated_at  datetime    not null default current_timestamp on update current_timestamp comment '更新时间',
    primary key (id),
    key idx_wf_node_run (run_id, id),
    key idx_wf_node_name (run_id, node_name)
) engine = InnoDB
  default charset = utf8mb4
  comment = '多Agent工作流节点执行记录';

create table if not exists agent_workflow_human_task
(
    id            bigint       not null auto_increment comment '主键',
    run_id        bigint       not null comment '工作流运行ID',
    user_id       bigint       not null comment '用户ID',
    store_id      bigint       null comment '门店ID',
    node_name     varchar(64)  not null default 'humanGate' comment '触发节点',
    reason        varchar(500) null comment '转人工/待审批原因',
    status        varchar(16)  not null default 'PENDING' comment 'PENDING/APPROVED/REJECTED/TIMEOUT/CANCELLED',
    request_json  longtext     null comment '待审批请求内容',
    response_json longtext     null comment '审批结果内容',
    approver_id   bigint       null comment '审批人ID',
    expires_at    datetime     null comment '期望处理时限',
    created_at    datetime     not null default current_timestamp comment '创建时间',
    updated_at    datetime     not null default current_timestamp on update current_timestamp comment '更新时间',
    finished_at   datetime     null comment '结束时间',
    primary key (id),
    key idx_wf_human_run (run_id),
    key idx_wf_human_status (status, created_at),
    key idx_wf_human_user (user_id)
) engine = InnoDB
  default charset = utf8mb4
  comment = '多Agent工作流人工任务（Phase 5 HITL 预留）';
