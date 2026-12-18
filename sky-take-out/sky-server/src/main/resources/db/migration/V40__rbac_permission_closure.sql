-- 权限收口：补后台控制器权限点、收紧平台账号
insert into sys_permission(code, name, type) values ('report:read', '查看经营报表', 'API')
  on duplicate key update name = values(name);
insert into sys_permission(code, name, type) values ('file:upload', '上传文件', 'API')
  on duplicate key update name = values(name);

insert ignore into sys_role_permission(role_code, perm_code) values
  ('PLATFORM_ADMIN','report:read'),
  ('MERCHANT_OWNER','report:read'),
  ('STORE_MANAGER','report:read'),
  ('PLATFORM_ADMIN','file:upload'),
  ('MERCHANT_OWNER','file:upload'),
  ('STORE_MANAGER','file:upload'),
  ('STORE_STAFF','file:upload');

-- 平台账号的门店隔离由 JwtTokenAdminInterceptor 按角色拦截门店写接口实现；
-- employee.store_id 为 NOT NULL，保留门店归属仅用于审计展示，不再作为写权限依据。
