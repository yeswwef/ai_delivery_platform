-- 已并入 Flyway V43（sky-take-out/sky-server/src/main/resources/db/migration/V43__dish_attributes_and_kb_validity.sql），保留仅作历史记录。
-- 菜品口味维度（酸甜苦辣）：新增 taste 字段并回填
-- 执行库：sky_take_out

alter table dish add column taste varchar(16) null comment '口味:甜/酸甜/酸辣/咸鲜/清淡/香辣' after ingredients;

-- 甜
update dish set taste = '甜' where name in ('王老吉', '北冰洋', '福州芋泥');
-- 酸甜
update dish set taste = '酸甜' where name in ('番茄浓汤', '冰镇酸梅饮');
-- 酸辣
update dish set taste = '酸辣' where name in ('老坛酸菜鱼', '经典酸菜鮰鱼', '金汤酸菜牛蛙');
-- 香辣 / 麻辣
update dish set taste = '香辣' where name in ('蜀味水煮草鱼', '剁椒鱼头', '香锅牛蛙', '馋嘴牛蛙');
-- 清淡
update dish set taste = '清淡' where name in ('米饭', '馒头', '炝炒圆白菜', '清炒西兰花', '蒜蓉娃娃菜', '清炒小油菜',
    '藜麦时蔬碗', '香煎豆腐蔬菜碗', '白灼鲜虾', '牛油果沙拉');
-- 其余有菜品的门店默认咸鲜（不含已下架/无菜品的店）
update dish set taste = '咸鲜' where taste is null and status = 1;

-- 校验
select store_id, taste, count(*) from dish where status = 1 group by store_id, taste order by store_id, taste;
