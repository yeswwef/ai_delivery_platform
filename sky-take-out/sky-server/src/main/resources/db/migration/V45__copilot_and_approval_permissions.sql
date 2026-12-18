-- V45：商家 Copilot 只读权限 + AI 写操作审批权限
insert into sys_permission(code, name, type) values ('copilot:read', '商家 AI 参谋', 'API')
  on duplicate key update name = values(name);
insert into sys_permission(code, name, type) values ('approval:manage', '审批 AI 写操作', 'API')
  on duplicate key update name = values(name);

insert ignore into sys_role_permission(role_code, perm_code) values
  ('PLATFORM_ADMIN','copilot:read'),
  ('MERCHANT_OWNER','copilot:read'),
  ('STORE_MANAGER','copilot:read'),
  ('PLATFORM_ADMIN','approval:manage'),
  ('MERCHANT_OWNER','approval:manage'),
  ('STORE_MANAGER','approval:manage');
