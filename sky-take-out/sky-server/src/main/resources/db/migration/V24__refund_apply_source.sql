-- 用户主动退款申请不依赖 Agent 任务，run_id 允许为空
alter table agent_refund_request modify column run_id bigint null;
