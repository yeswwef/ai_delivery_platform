-- ============================================================
-- demo 演示数据（幂等，可反复执行）
-- 覆盖：演示用户 demo/123456、默认地址、清空购物车、清空 demo 的 AI 会话、
--       store 11（真香小馆·农大店）补齐分类与菜单
-- 基础数据（4 家门店、订单历史、知识库、224 条评测用例）来自容器初始化种子
-- deploy/mysql/init/02-seed.sql
-- ============================================================
SET NAMES utf8mb4;

-- ---------- 1) 农大店 (store_id=11) 分类与菜单 ----------
INSERT INTO category (store_id, type, name, sort, status, create_time, update_time)
SELECT 11, 1, x.name, x.sort, 1, NOW(), NOW()
FROM (
  SELECT '酒水饮料' AS name, 1 AS sort UNION ALL
  SELECT '传统主食', 2 UNION ALL
  SELECT '新鲜时蔬', 3 UNION ALL
  SELECT '特色蒸菜', 4 UNION ALL
  SELECT '水煮鱼', 5
) x
WHERE NOT EXISTS (SELECT 1 FROM category c WHERE c.store_id = 11 AND c.name = x.name);

INSERT INTO dish (store_id, name, category_id, price, image, description, status, create_time, update_time, create_user, update_user, spicy_level, cooking_method, is_fried, ingredients, taste)
SELECT 11, d.name,
       (SELECT c.id FROM category c WHERE c.store_id = 11 AND c.name = dc.name ORDER BY c.id LIMIT 1),
       d.price, d.image, d.description, d.status, NOW(), NOW(), d.create_user, d.update_user,
       d.spicy_level, d.cooking_method, d.is_fried, d.ingredients, d.taste
FROM dish d
JOIN category dc ON dc.id = d.category_id
WHERE d.store_id = 1
  AND d.name IN ('王老吉','米饭','清炒西兰花','梅菜扣肉','清蒸鲈鱼','老坛酸菜鱼','炸鸡腿','苦瓜炒蛋')
  AND NOT EXISTS (SELECT 1 FROM dish x WHERE x.store_id = 11 AND x.name = d.name);

-- ---------- 2) 演示用户 demo/123456 (user_id=5) ----------
INSERT INTO `user` (id, username, password, name, phone, sex, create_time)
VALUES (5, 'demo', '8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92', '演示顾客', '13800000000', '1', NOW())
ON DUPLICATE KEY UPDATE username = VALUES(username), password = VALUES(password), name = VALUES(name), phone = VALUES(phone);

-- ---------- 3) 默认地址 ----------
DELETE FROM address_book WHERE user_id = 5;
INSERT INTO address_book (user_id, consignee, sex, phone, province_code, province_name, city_code, city_name, district_code, district_name, detail, label, is_default)
VALUES (5, '演示顾客', '1', '13800000000', '11', '北京市', '1101', '市辖区', '110102', '西城区', '演示路 1 号', '公司', 1);

-- ---------- 4) 清空购物车 ----------
DELETE FROM shopping_cart WHERE user_id = 5;

-- ---------- 5) 清空 demo 的 AI 会话（保留历史订单，供“查订单”演示） ----------
DELETE FROM ai_tool_call WHERE conversation_id IN (SELECT id FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_feedback WHERE conversation_id IN (SELECT id FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_run WHERE conversation_id IN (SELECT id FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_message WHERE conversation_id IN (SELECT id FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_chat_slot WHERE conversation_id IN (SELECT id FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_chat_memory WHERE conversation_id IN (SELECT CAST(id AS CHAR) FROM ai_conversation WHERE user_id = 5);
DELETE FROM ai_conversation WHERE user_id = 5;
