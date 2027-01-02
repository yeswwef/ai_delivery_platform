-- Step7：Router 影子/灰度观测字段（只增列，不改历史数据）
alter table ai_run
    add column shadow_route varchar(32) null comment 'Step7 影子候选 Route',
    add column shadow_domains varchar(255) null comment 'Step7 影子候选领域',
    add column shadow_diff varchar(255) null comment 'Step7 影子差异原因';
