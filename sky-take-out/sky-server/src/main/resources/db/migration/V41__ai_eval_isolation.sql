-- 第二项：AI 评测可信度
-- 1) 评测用例带门店上下文，避免"无门店→全量菜单"的宽松通过
alter table ai_eval_case
    add column store_id bigint not null default 1 comment '评测门店' after category;

-- 2) 评测专用账号：会话/消息/run 全部落在这个账号下，评测结束即清理，不污染真实会话与运营统计
insert ignore into `user` (id, username, name, create_time)
values (900000001, 'ai_eval_bot', 'AI评测账号', now());
