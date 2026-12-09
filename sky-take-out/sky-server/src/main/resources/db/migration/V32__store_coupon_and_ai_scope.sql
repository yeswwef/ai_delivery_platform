-- V32: 门店优惠券 + AI 会话门店归属
alter table coupon_template add column store_id bigint not null default 1 after id;
alter table coupon_template add column scope varchar(16) not null default 'STORE' after store_id;
update coupon_template set store_id = 1, scope = 'ALL' where scope is null or scope = 'STORE';
create index idx_coupon_template_store on coupon_template(store_id, status);

alter table user_coupon add column store_id bigint not null default 1 after template_id;
alter table user_coupon add column order_id bigint null after status;
create index idx_user_coupon_store on user_coupon(store_id, user_id, status);

alter table ai_conversation add column store_id bigint not null default 1 after user_id;
alter table ai_run add column store_id bigint not null default 1 after user_id;
create index idx_ai_conversation_store on ai_conversation(store_id, user_id);
create index idx_ai_run_store on ai_run(store_id, user_id);

create table if not exists store_promotion (
  id bigint auto_increment primary key,
  store_id bigint not null,
  merchant_id bigint null,
  type varchar(32) not null,
  title varchar(100) not null,
  rules_json text null,
  start_time datetime null,
  end_time datetime null,
  status tinyint not null default 1,
  create_time datetime not null default current_timestamp,
  update_time datetime not null default current_timestamp on update current_timestamp,
  key idx_store_promotion_store (store_id, status, start_time, end_time)
) engine=InnoDB default charset=utf8mb4;
