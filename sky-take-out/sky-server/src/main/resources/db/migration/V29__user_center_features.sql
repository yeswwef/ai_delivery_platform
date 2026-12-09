-- 用户中心：浏览记录 / 会员 / 优惠券
create table if not exists browse_history (
  id bigint primary key auto_increment,
  user_id bigint not null,
  shop_id bigint not null,
  shop_name varchar(64),
  shop_image varchar(255),
  create_time datetime not null,
  key idx_browse_user (user_id, create_time)
) engine=InnoDB default charset=utf8mb4;

create table if not exists user_membership (
  id bigint primary key auto_increment,
  user_id bigint not null,
  level varchar(16) not null,
  price decimal(10,2) not null,
  start_time datetime not null,
  end_time datetime not null,
  create_time datetime not null,
  key idx_member_user (user_id, end_time)
) engine=InnoDB default charset=utf8mb4;

create table if not exists coupon_template (
  id bigint primary key auto_increment,
  name varchar(64) not null,
  amount decimal(10,2) not null,
  min_amount decimal(10,2) not null default 0,
  daily_limit int not null default 50,
  valid_days int not null default 2,
  status int not null default 1
) engine=InnoDB default charset=utf8mb4;

create table if not exists user_coupon (
  id bigint primary key auto_increment,
  user_id bigint not null,
  template_id bigint not null,
  code varchar(32) not null,
  status varchar(16) not null,
  receive_date date not null,
  receive_time datetime not null,
  expire_time datetime not null,
  use_time datetime null,
  unique key uk_user_template_day (user_id, template_id, receive_date),
  key idx_coupon_user (user_id, status)
) engine=InnoDB default charset=utf8mb4;

insert into coupon_template(name, amount, min_amount, daily_limit, valid_days, status)
select '新人 5 元券', 5.00, 20.00, 50, 2, 1 from dual
where not exists (select 1 from coupon_template where name='新人 5 元券');
insert into coupon_template(name, amount, min_amount, daily_limit, valid_days, status)
select '满 30 减 8', 8.00, 30.00, 50, 2, 1 from dual
where not exists (select 1 from coupon_template where name='满 30 减 8');
insert into coupon_template(name, amount, min_amount, daily_limit, valid_days, status)
select '满 60 减 15', 15.00, 60.00, 50, 2, 1 from dual
where not exists (select 1 from coupon_template where name='满 60 减 15');
insert into coupon_template(name, amount, min_amount, daily_limit, valid_days, status)
select '满 100 减 25', 25.00, 100.00, 50, 2, 1 from dual
where not exists (select 1 from coupon_template where name='满 100 减 25');
