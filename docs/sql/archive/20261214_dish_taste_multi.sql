-- 已并入 Flyway V43（sky-take-out/sky-server/src/main/resources/db/migration/V43__dish_attributes_and_kb_validity.sql），保留仅作历史记录。
-- 口味多值化 + 苦味菜品补齐（2026-12-14 第三批）
-- 前置：20261214_dish_taste.sql 已执行
-- 执行库：sky_take_out

-- 1. taste 从单值扩成多值（逗号分隔）：酸甜 = "酸,甜"，酸辣 = "酸,辣"
alter table dish modify column taste varchar(64) null comment '口味多值:甜/酸/辣/苦/咸鲜/清淡，逗号分隔' after ingredients;

-- 2. 复合口味回填
update dish set taste = '甜' where name in ('王老吉', '北冰洋', '福州芋泥');
update dish set taste = '酸,甜' where name in ('番茄浓汤', '冰镇酸梅饮');
update dish set taste = '酸,辣' where name in ('老坛酸菜鱼', '经典酸菜鮰鱼', '金汤酸菜牛蛙');
update dish set taste = '辣,香' where name in ('蜀味水煮草鱼', '剁椒鱼头', '香锅牛蛙', '馋嘴牛蛙');
update dish set taste = '清淡' where name in ('米饭', '馒头', '炝炒圆白菜', '清炒西兰花', '蒜蓉娃娃菜', '清炒小油菜',
    '藜麦时蔬碗', '香煎豆腐蔬菜碗', '白灼鲜虾', '牛油果沙拉');
update dish set taste = '咸鲜' where taste is null or taste = '';

-- 3. 苦味菜品：原菜单没有苦味菜，补两道真实菜品（新鲜时蔬类目 19，金山店）
insert into dish (store_id, name, category_id, price, image, description, status,
                  create_time, update_time, create_user, update_user,
                  spicy_level, cooking_method, is_fried, ingredients, taste)
values (1, '苦瓜炒蛋', 19, 18.00, '', '苦瓜清炒鸡蛋，微苦回甘', 1, now(), now(), 1, 1, 0, '炒', 0, '苦瓜,鸡蛋', '苦'),
       (1, '凉拌苦菊', 19, 12.00, '', '苦菊凉拌，清爽微苦', 1, now(), now(), 1, 1, 0, '拌', 0, '苦菊,花生', '苦');

-- 4. 校验
select store_id, name, taste, cooking_method, is_fried from dish where store_id = 1 and status = 1 order by taste, id;
select taste, count(*) from dish where store_id = 1 and status = 1 group by taste;
