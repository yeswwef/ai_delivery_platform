-- V44：加宽 employee.password 以容纳 {sha256}<64 位> 哈希
-- 说明：原列 varchar(64) 只能存 32 位 md5 或明文；登录已支持 {sha256} 前缀。
-- 幂等：以列长度判断，已加宽则跳过。

SET @db := DATABASE();
SET @len := (SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA=@db AND TABLE_NAME='employee' AND COLUMN_NAME='password');
SET @s := IF(@len < 100,
  'ALTER TABLE employee MODIFY COLUMN password VARCHAR(100) NOT NULL COMMENT ''登录口令：兼容历史明文/md5，新哈希使用 {sha256} 前缀''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
