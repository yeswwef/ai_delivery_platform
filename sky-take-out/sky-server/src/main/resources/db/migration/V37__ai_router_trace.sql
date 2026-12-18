alter table ai_run
    add column route varchar(32) null comment 'Router 判定的执行路线',
    add column route_confidence decimal(4,2) null comment '路由置信度 0-1',
    add column handler varchar(32) null comment '实际执行的 Handler',
    add column route_reason varchar(255) null comment '路由原因';

create index idx_ai_run_route on ai_run (route);
