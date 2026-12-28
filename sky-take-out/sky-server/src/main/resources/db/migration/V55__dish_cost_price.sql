-- V55：菜品成本价字段（用于毛利率与低毛利分析）
-- 说明：幂等迁移；已有列则跳过。cost_price 为空表示该菜品尚未维护成本。

SET @db := DATABASE();

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='cost_price');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN cost_price DECIMAL(10,2) DEFAULT NULL COMMENT ''单份成本价（元），NULL=未维护'' AFTER price',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
