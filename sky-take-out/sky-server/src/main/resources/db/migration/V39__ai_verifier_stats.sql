alter table ai_run
    add column verified tinyint(1) not null default 1 comment 'AnswerVerifier 是否通过：1 通过，0 拦截',
    add column verify_issues varchar(512) null comment 'AnswerVerifier 拦截原因，多个用分号分隔';

create index idx_ai_run_verified on ai_run (verified);
