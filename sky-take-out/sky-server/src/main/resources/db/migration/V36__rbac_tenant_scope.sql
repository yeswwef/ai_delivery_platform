-- V36: RBAC + tenant/store data scope foundation
-- 约定：merchant = 租户，store = 数据边界；employee 绑定 merchant + store + role。

alter table employee
    add column role_code varchar(32) not null default 'STORE_STAFF' after store_id,
    add column token_version int not null default 0 after role_code;

create table if not exists sys_role (
    code varchar(32) primary key,
    name varchar(64) not null,
    data_scope varchar(16) not null,
    builtin tinyint not null default 1
);

create table if not exists sys_permission (
    code varchar(64) primary key,
    name varchar(64) not null,
    type varchar(16) not null default 'API'
);

create table if not exists sys_role_permission (
    role_code varchar(32) not null,
    perm_code varchar(64) not null,
    primary key (role_code, perm_code)
);

create table if not exists audit_log (
    id bigint primary key auto_increment,
    employee_id bigint,
    merchant_id bigint,
    store_id bigint,
    action varchar(64) not null,
    resource varchar(64),
    resource_id varchar(64),
    result varchar(16) not null default 'SUCCESS',
    ip varchar(64),
    user_agent varchar(255),
    trace_id varchar(64),
    detail_json text,
    created_at datetime not null default current_timestamp,
    key idx_audit_store_time (store_id, created_at)
);

insert into sys_role(code, name, data_scope) values
 ('PLATFORM_ADMIN','平台管理员','PLATFORM'),
 ('MERCHANT_OWNER','商户老板','MERCHANT'),
 ('STORE_MANAGER','门店店长','STORE'),
 ('STORE_STAFF','门店员工','STORE')
on duplicate key update name=values(name), data_scope=values(data_scope);

insert into sys_permission(code, name, type) values
 ('order:read','查看订单','API'),
 ('order:write','处理订单','API'),
 ('refund:read','查看退款','API'),
 ('refund:approve','审批退款','API'),
 ('menu:read','查看菜单','API'),
 ('menu:write','维护菜单','API'),
 ('coupon:read','查看优惠券','API'),
 ('coupon:write','维护优惠券','API'),
 ('employee:read','查看员工','API'),
 ('employee:write','维护员工','API'),
 ('review:read','查看评价','API'),
 ('review:audit','审核评价','API'),
 ('review:reply','回复评价','API'),
 ('store:read','查看门店','API'),
 ('store:write','维护门店','API'),
 ('platform:cross-store','跨店查询','API'),
 ('ai:ops','AI 运营','API')
on duplicate key update name=values(name), type=values(type);

insert into sys_role_permission(role_code, perm_code)
select 'PLATFORM_ADMIN', code from sys_permission
on duplicate key update role_code=values(role_code);
insert into sys_role_permission(role_code, perm_code)
select 'MERCHANT_OWNER', code from sys_permission where code not in ('platform:cross-store')
on duplicate key update role_code=values(role_code);
insert into sys_role_permission(role_code, perm_code) values
 ('STORE_MANAGER','order:read'),('STORE_MANAGER','order:write'),
 ('STORE_MANAGER','refund:read'),('STORE_MANAGER','refund:approve'),
 ('STORE_MANAGER','menu:read'),('STORE_MANAGER','menu:write'),
 ('STORE_MANAGER','coupon:read'),('STORE_MANAGER','coupon:write'),
 ('STORE_MANAGER','employee:read'),('STORE_MANAGER','employee:write'),
 ('STORE_MANAGER','review:read'),('STORE_MANAGER','review:audit'),('STORE_MANAGER','review:reply'),
 ('STORE_MANAGER','store:read'),
 ('STORE_STAFF','order:read'),('STORE_STAFF','order:write'),
 ('STORE_STAFF','menu:read'),('STORE_STAFF','review:read'),
 ('STORE_STAFF','review:reply'),('STORE_STAFF','store:read')
on duplicate key update role_code=values(role_code);

-- 现有账号回填：admin 是平台管理员（仍绑定金山店用于演示），三个店长是 STORE_MANAGER
update employee set role_code='PLATFORM_ADMIN' where username='admin';
update employee set role_code='STORE_MANAGER' where username in ('store1admin','store2admin','store3admin');
update employee set role_code='STORE_STAFF'
where role_code is null or role_code='' or username in ('hadeng','curry','laoer','kobi','zhangtest','teststore');

create index idx_employee_role on employee(role_code);
