-- 已并入 Flyway V43（sky-take-out/sky-server/src/main/resources/db/migration/V43__dish_attributes_and_kb_validity.sql），保留仅作历史记录。
-- P0 修复：菜品属性字段 + 知识库时效字段
-- 执行：mysql -h 192.168.40.133 -uroot -p1234 -D sky_take_out < 本文件

ALTER TABLE dish
    ADD COLUMN spicy_level TINYINT NOT NULL DEFAULT 0 COMMENT '辣度 0不辣 1微辣 2中辣 3特辣',
    ADD COLUMN cooking_method VARCHAR(16) DEFAULT NULL COMMENT '烹饪方式：炸/煎/蒸/烤/煮/炖/灼/炒/拌/烧/饮',
    ADD COLUMN is_fried TINYINT NOT NULL DEFAULT 0 COMMENT '是否油炸 0否 1是',
    ADD COLUMN ingredients VARCHAR(255) DEFAULT NULL COMMENT '主要食材（顿号分隔）';

ALTER TABLE ai_knowledge_chunk
    ADD COLUMN valid_from DATETIME DEFAULT NULL COMMENT '生效开始时间，NULL=立即生效',
    ADD COLUMN valid_to DATETIME DEFAULT NULL COMMENT '生效结束时间，NULL=长期有效';

-- 1) 食材：优先取“原料：/配料：”之后的内容，否则取描述第一个短句
UPDATE dish
SET ingredients = REPLACE(REPLACE(REPLACE(REPLACE(TRIM(description), '原料：', ''), '配料：', ''), '，', '、'), '、汤', '')
WHERE description IS NOT NULL AND (description LIKE '%原料：%' OR description LIKE '%配料：%');

UPDATE dish
SET ingredients = SUBSTRING_INDEX(description, '，', 1)
WHERE ingredients IS NULL AND description IS NOT NULL AND description <> '' AND description LIKE '%、%';

-- 2) 是否油炸
UPDATE dish
SET is_fried = 1
WHERE name LIKE '%炸%' OR description LIKE '%油炸%';

-- 3) 烹饪方式（按优先级）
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

-- 4) 辣度（默认值，具体可选辣度仍以 dish_flavor 为准）
UPDATE dish
SET spicy_level = CASE
    WHEN name LIKE '%水煮%' OR name LIKE '%剁椒%' OR name LIKE '%香锅%' OR name LIKE '%馋嘴%'
         OR name LIKE '%麻辣%' OR name LIKE '%沸腾%' OR name LIKE '%辣子%' THEN 3
    WHEN name LIKE '%酸菜%' OR name LIKE '%干锅%' OR name LIKE '%辣%' THEN 2
    ELSE 0
END;

-- 5) 有“辣度”口味选项且包含“不辣”的菜，记录可做不辣（用于文案提示，不覆盖默认辣度）
--    这里不改字段，靠 dish_flavor 判断。
