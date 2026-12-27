-- V50: 平台化演示数据调整
-- 把原来同一商户下的“真香小馆”连锁分店，调整为平台整合的独立店铺品牌与独立商户归属。
-- 只修改商户、门店、员工归属与门店别名数据，不改动业务表结构。
-- 语句保持幂等，可手工执行，也可由 Flyway 在下次启动时自动补记。

UPDATE merchant
SET name = '金山蜀味牛蛙餐饮店',
    contact_name = '王老板',
    contact_phone = '13700000001',
    status = 1
WHERE id = 1;

INSERT INTO merchant (id, name, contact_name, contact_phone, status) VALUES
    (8, '台江鲜味食堂', '林老板', '13700000008', 1),
    (9, '仓山炭烤工坊', '陈老板', '13700000009', 1),
    (10, '农大便利超市', '张老板', '13700000010', 1)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    contact_name = VALUES(contact_name),
    contact_phone = VALUES(contact_phone),
    status = 1;

UPDATE store
SET merchant_id = 1,
    name = '金山蜀味牛蛙馆',
    store_type = '川湘菜',
    description = '金山社区川湘菜馆，牛蛙、烤鱼与家常小炒现点现做'
WHERE id = 1;

UPDATE store
SET merchant_id = 8,
    name = '台江鲜味食堂',
    store_type = '闽味海鲜',
    description = '上下杭街区风味食堂，海鲜小炒与轻食简餐'
WHERE id = 2;

UPDATE store
SET merchant_id = 9,
    name = '仓山炭烤工坊',
    store_type = '烤肉轻食',
    description = '仓山万达炭火烤肉，配时蔬与轻食沙拉'
WHERE id = 3;

UPDATE store
SET merchant_id = 10,
    name = '农大便利驿站',
    store_type = '便利店',
    description = '福建农林大学校内便民驿站，零食饮料与日用百货'
WHERE id = 11;

-- 员工跟随门店归属：平台管理员继续归属门店1的商户，门店员工改到对应独立商户
UPDATE employee
SET merchant_id = 8,
    name = '台江鲜味食堂店长'
WHERE store_id = 2
  AND role_code <> 'PLATFORM_ADMIN';

UPDATE employee
SET merchant_id = 9,
    name = '仓山炭烤工坊店长'
WHERE store_id = 3
  AND role_code <> 'PLATFORM_ADMIN';

UPDATE employee
SET merchant_id = 10,
    name = '农大便利店长'
WHERE store_id = 11
  AND role_code <> 'PLATFORM_ADMIN';

UPDATE employee
SET name = '金山蜀味牛蛙馆店长'
WHERE store_id = 1
  AND username = 'store1admin';

-- 补齐独立门店别名：新品牌名、常见简称，以及 V49 新增门店的品牌别名
DELETE FROM store_alias
WHERE alias IN (
    '金山蜀味牛蛙馆', '蜀味牛蛙馆', '蜀味牛蛙',
    '台江鲜味食堂', '鲜味食堂',
    '仓山炭烤工坊', '炭烤工坊',
    '农大便利驿站', '便利驿站',
    '晨光咖啡', '茶语时光', '鲜果汇', '乐享便利', '火山汉堡', '轻食研究所'
);

INSERT INTO store_alias (store_id, alias) VALUES
    (1, '金山蜀味牛蛙馆'),
    (1, '蜀味牛蛙馆'),
    (1, '蜀味牛蛙'),
    (2, '台江鲜味食堂'),
    (2, '鲜味食堂'),
    (3, '仓山炭烤工坊'),
    (3, '炭烤工坊'),
    (11, '农大便利驿站'),
    (11, '便利驿站'),
    (12, '晨光咖啡'),
    (13, '茶语时光'),
    (14, '鲜果汇'),
    (15, '乐享便利'),
    (16, '火山汉堡'),
    (17, '轻食研究所');
