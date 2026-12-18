-- Flyway 11 在 MySQL 上会读取 performance_schema.user_variables_by_thread，
-- 应用账号需额外授权，否则启动时报 "SELECT command denied to user 'sky' ... for table 'user_variables_by_thread'".
-- 该授权只给只读权限，不影响业务库权限。
GRANT SELECT ON performance_schema.* TO 'sky'@'%';
FLUSH PRIVILEGES;
