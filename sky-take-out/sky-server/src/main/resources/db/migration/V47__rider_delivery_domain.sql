-- V47：骑手履约域（骑手、配送任务、任务事件、骑手位置、异常上报、收入流水）
create table if not exists rider (
  id bigint not null auto_increment,
  phone varchar(20) not null,
  password_hash varchar(128) not null,
  name varchar(50) not null,
  avatar varchar(255) null,
  store_id bigint null,
  status varchar(16) not null default 'OFFLINE',
  enabled tinyint(1) not null default 1,
  health_cert_status varchar(16) not null default 'PENDING',
  health_cert_expire date null,
  training_passed tinyint(1) not null default 0,
  active_tasks int not null default 0,
  max_concurrent int not null default 3,
  balance decimal(10,2) not null default 0.00,
  token_version int not null default 0,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  primary key (id),
  unique key uk_rider_phone (phone),
  key idx_rider_store_status (store_id, status)
) engine=InnoDB default charset=utf8mb4 comment='骑手';

create table if not exists delivery_task (
  id bigint not null auto_increment,
  order_id bigint not null,
  order_number varchar(64) not null,
  store_id bigint not null,
  rider_id bigint null,
  pickup_addr varchar(255) not null,
  pickup_lat decimal(10,7) null,
  pickup_lng decimal(10,7) null,
  drop_addr varchar(255) not null,
  drop_lat decimal(10,7) null,
  drop_lng decimal(10,7) null,
  customer_name varchar(50) null,
  customer_phone varchar(20) null,
  remark varchar(255) null,
  items_summary varchar(500) null,
  distance_m int null,
  eta_minutes int null,
  delivery_fee decimal(10,2) null,
  status varchar(16) not null default 'PENDING',
  accepted_at datetime null,
  arrived_at datetime null,
  picked_up_at datetime null,
  delivered_at datetime null,
  cancelled_at datetime null,
  cancel_reason varchar(255) null,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  primary key (id),
  unique key uk_delivery_task_order (order_id),
  key idx_delivery_task_status_store (status, store_id),
  key idx_delivery_task_rider_status (rider_id, status)
) engine=InnoDB default charset=utf8mb4 comment='配送任务';

create table if not exists delivery_task_event (
  id bigint not null auto_increment,
  task_id bigint not null,
  order_id bigint not null,
  event varchar(32) not null,
  rider_id bigint null,
  payload_json text null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  key idx_delivery_task_event_task (task_id, id)
) engine=InnoDB default charset=utf8mb4 comment='配送任务状态事件';

create table if not exists rider_location (
  rider_id bigint not null,
  lat decimal(10,7) not null,
  lng decimal(10,7) not null,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  primary key (rider_id)
) engine=InnoDB default charset=utf8mb4 comment='骑手最新位置';

create table if not exists delivery_exception (
  id bigint not null auto_increment,
  task_id bigint not null,
  order_id bigint not null,
  rider_id bigint not null,
  type varchar(32) not null,
  remark varchar(500) null,
  status varchar(16) not null default 'OPEN',
  handled_by bigint null,
  handled_note varchar(500) null,
  created_at datetime not null default current_timestamp,
  handled_at datetime null,
  primary key (id),
  key idx_delivery_exception_task (task_id),
  key idx_delivery_exception_rider (rider_id)
) engine=InnoDB default charset=utf8mb4 comment='配送异常上报';

create table if not exists rider_income_ledger (
  id bigint not null auto_increment,
  rider_id bigint not null,
  task_id bigint null,
  order_id bigint null,
  type varchar(32) not null,
  amount decimal(10,2) not null,
  description varchar(255) null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  unique key uk_income_task_type (task_id, type),
  key idx_income_rider_created (rider_id, created_at)
) engine=InnoDB default charset=utf8mb4 comment='骑手收入流水';

-- 骑手管理权限（平台/商户）
insert into sys_permission(code, name, type) values ('rider:manage', '骑手管理', 'API')
  on duplicate key update name = values(name);
insert ignore into sys_role_permission(role_code, perm_code) values
  ('PLATFORM_ADMIN','rider:manage'),
  ('MERCHANT_OWNER','rider:manage');

-- 演示骑手（密码 123456，{sha256}）
insert ignore into rider
  (phone, password_hash, name, store_id, status, enabled, health_cert_status, health_cert_expire, training_passed, active_tasks, max_concurrent, balance, token_version)
values
  ('13800005678', '{sha256}8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '张三', 1, 'OFFLINE', 1, 'APPROVED', '2027-12-31', 1, 0, 3, 0.00, 0),
  ('13800005679', '{sha256}8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '李四', 2, 'OFFLINE', 1, 'APPROVED', '2027-12-31', 1, 0, 3, 0.00, 0),
  ('13800005680', '{sha256}8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '王五', 3, 'OFFLINE', 1, 'APPROVED', '2027-12-31', 1, 0, 3, 0.00, 0),
  ('13800005681', '{sha256}8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '赵六', 11, 'OFFLINE', 1, 'APPROVED', '2027-12-31', 1, 0, 3, 0.00, 0);
