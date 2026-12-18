-- V46：商家 AI 参谋对话（多轮）与可观测运行记录
create table if not exists copilot_conversation (
  id bigint not null auto_increment,
  employee_id bigint not null,
  store_id bigint null,
  days int not null default 7,
  title varchar(120) null,
  constraints_json text null,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  primary key (id),
  key idx_copilot_conversation_employee (employee_id, updated_at)
) engine=InnoDB default charset=utf8mb4 comment='商家 AI 参谋对话会话';

create table if not exists copilot_message (
  id bigint not null auto_increment,
  conversation_id bigint not null,
  role varchar(16) not null,
  content text not null,
  meta_json text null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  key idx_copilot_message_conversation (conversation_id, id)
) engine=InnoDB default charset=utf8mb4 comment='商家 AI 参谋对话消息';

create table if not exists copilot_run (
  id bigint not null auto_increment,
  conversation_id bigint null,
  employee_id bigint null,
  store_id bigint null,
  days int null,
  question varchar(1000) null,
  data_fields varchar(500) null,
  llm_used tinyint(1) not null default 0,
  latency_ms int not null default 0,
  error_msg varchar(500) null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  key idx_copilot_run_created (created_at)
) engine=InnoDB default charset=utf8mb4 comment='商家 AI 参谋对话运行记录';
