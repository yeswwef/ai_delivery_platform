-- P4.1 refund closure: merchant approval + order refund state
alter table orders add column refund_status tinyint not null default 0 comment '0 none, 1 refunded';
alter table orders add column refund_time datetime null;
alter table agent_refund_request add column approved_by varchar(64) null;
alter table agent_refund_request add column approved_at datetime null;
alter table agent_refund_request add column remark varchar(255) null;
