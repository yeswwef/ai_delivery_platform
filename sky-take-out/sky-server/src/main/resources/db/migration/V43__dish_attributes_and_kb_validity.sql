-- V43：菜品属性字段（辣度/烹饪方式/是否油炸/食材/口味）+ 知识库时效字段
-- 来源：并入 docs/sql/archive/20261214_p0_dish_attributes_and_kb_validity.sql、
--       20261214_dish_taste.sql、20261214_dish_taste_multi.sql
-- 说明：幂等迁移，已存在列则跳过；回填 UPDATE 可重复执行；两条苦味菜品改为条件插入。

SET @db := DATABASE();

-- 1) dish.spicy_level
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='spicy_level');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN spicy_level TINYINT NOT NULL DEFAULT 0 COMMENT ''辣度 0不辣 1微辣 2中辣 3特辣''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 2) dish.cooking_method
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='cooking_method');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN cooking_method VARCHAR(16) DEFAULT NULL COMMENT ''烹饪方式：炸/煎/蒸/烤/煮/炖/灼/炒/拌/烧/饮''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 3) dish.is_fried
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='is_fried');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN is_fried TINYINT NOT NULL DEFAULT 0 COMMENT ''是否油炸 0否 1是''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 4) dish.ingredients
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='ingredients');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN ingredients VARCHAR(255) DEFAULT NULL COMMENT ''主要食材（顿号分隔）''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 5) dish.taste（多值：甜/酸/辣/苦/咸鲜/清淡，逗号分隔）
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='dish' AND COLUMN_NAME='taste');
SET @s := IF(@c=0,
  'ALTER TABLE dish ADD COLUMN taste VARCHAR(64) NULL COMMENT ''口味多值:甜/酸/辣/苦/咸鲜/清淡，逗号分隔'' AFTER ingredients',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 6) ai_knowledge_chunk.valid_from
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='ai_knowledge_chunk' AND COLUMN_NAME='valid_from');
SET @s := IF(@c=0,
  'ALTER TABLE ai_knowledge_chunk ADD COLUMN valid_from DATETIME DEFAULT NULL COMMENT ''生效开始时间，NULL=立即生效''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 7) ai_knowledge_chunk.valid_to
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA=@db AND TABLE_NAME='ai_knowledge_chunk' AND COLUMN_NAME='valid_to');
SET @s := IF(@c=0,
  'ALTER TABLE ai_knowledge_chunk ADD COLUMN valid_to DATETIME DEFAULT NULL COMMENT ''生效结束时间，NULL=长期有效''',
  'SELECT 1');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ===================== 回填（幂等） =====================

-- 食材：优先取“原料：/配料：”之后的内容，否则取描述第一个短句
UPDATE dish
SET ingredients = REPLACE(REPLACE(REPLACE(REPLACE(TRIM(description), '原料：', ''), '配料：', ''), '，', '、'), '、汤', '')
WHERE description IS NOT NULL
  AND (description LIKE '%原料：%' OR description LIKE '%配料：%')
  AND (ingredients IS NULL OR ingredients = '');

UPDATE dish
SET ingredients = SUBSTRING_INDEX(description, '，', 1)
WHERE (ingredients IS NULL OR ingredients = '')
  AND description IS NOT NULL AND description <> '' AND description LIKE '%、%';

-- 是否油炸
UPDATE dish
SET is_fried = 1
WHERE name LIKE '%炸%' OR description LIKE '%油炸%';

-- 烹饪方式（按优先级）
UPDATE dish
SET cooking_method = CASE
    WHEN is_fried = 1 THEN '炸'
    WHEN name LIKE '%烤%' THEN '烤'
    WHEN name LIKE '%香煎%' OR name LIKE '%煎%' THEN '煎'
    WHEN name LIKE '%清蒸%' OR name LIKE '%蒸%' THEN '蒸'
    WHEN name LIKE '%炖%' THEN '炖'
    WHEN name LIKE '%白灼%' THEN '灼'
    WHEN name LIKE '%清炒%' OR name LIKE '%炒%' OR name LIKE '%蒜蓉%' OR name LIKE '%炝%' THEN '炒'
    WHEN name LIKE '%凉拌%' OR name LIKE '%沙拉%' THEN '拌'
    WHEN name LIKE '%烧%' THEN '烧'
    WHEN name LIKE '%汤%' OR name LIKE '%粥%' THEN '煮'
    WHEN name LIKE '%饮%' OR name LIKE '%茶%' OR name LIKE '%汁%' OR name LIKE '%酒%' OR name LIKE '%梅%' THEN '饮'
    ELSE '煮'
END
WHERE cooking_method IS NULL;

-- 辣度（默认值，具体可选辣度仍以 dish_flavor 为准）
UPDATE dish
SET spicy_level = CASE
    WHEN name LIKE '%水煮%' OR name LIKE '%剁椒%' OR name LIKE '%香锅%' OR name LIKE '%馋嘴%'
         OR name LIKE '%麻辣%' OR name LIKE '%沸腾%' OR name LIKE '%辣子%' THEN 3
    WHEN name LIKE '%酸菜%' OR name LIKE '%干锅%' OR name LIKE '%辣%' THEN 2
    ELSE 0
END;

-- 口味多值回填
UPDATE dish SET taste = '甜' WHERE name IN ('王老吉', '北冰洋', '福州芋泥');
UPDATE dish SET taste = '酸,甜' WHERE name IN ('番茄浓汤', '冰镇酸梅饮');
UPDATE dish SET taste = '酸,辣' WHERE name IN ('老坛酸菜鱼', '经典酸菜鮰鱼', '金汤酸菜牛蛙');
UPDATE dish SET taste = '辣,香' WHERE name IN ('蜀味水煮草鱼', '剁椒鱼头', '香锅牛蛙', '馋嘴牛蛙');
UPDATE dish SET taste = '清淡' WHERE name IN ('米饭', '馒头', '炝炒圆白菜', '清炒西兰花', '蒜蓉娃娃菜', '清炒小油菜',
    '藜麦时蔬碗', '香煎豆腐蔬菜碗', '白灼鲜虾', '牛油果沙拉');
UPDATE dish SET taste = '咸鲜' WHERE taste IS NULL OR taste = '';

-- 苦味菜品（原菜单没有苦味菜，补两道；新鲜时蔬类目 19，金山店）
INSERT INTO dish (store_id, name, category_id, price, image, description, status,
                  create_time, update_time, create_user, update_user,
                  spicy_level, cooking_method, is_fried, ingredients, taste)
SELECT 1, '苦瓜炒蛋', 19, 18.00, '', '苦瓜清炒鸡蛋，微苦回甘', 1,
       NOW(), NOW(), 1, 1, 0, '炒', 0, '苦瓜,鸡蛋', '苦'
WHERE NOT EXISTS (SELECT 1 FROM dish WHERE store_id = 1 AND name = '苦瓜炒蛋');

INSERT INTO dish (store_id, name, category_id, price, image, description, status,
                  create_time, update_time, create_user, update_user,
                  spicy_level, cooking_method, is_fried, ingredients, taste)
SELECT 1, '凉拌苦菊', 19, 12.00, '', '苦菊凉拌，清爽微苦', 1,
       NOW(), NOW(), 1, 1, 0, '拌', 0, '苦菊,花生', '苦'
WHERE NOT EXISTS (SELECT 1 FROM dish WHERE store_id = 1 AND name = '凉拌苦菊');
