-- V31: 多门店阶段 1，商户-门店两层 + 门店数据隔离字段
-- 决策：菜单每店独立；配送先按半径；当前一个商户账号绑定一个门店。

-- 1. 商户
create table if not exists merchant (
    id bigint not null auto_increment,
    name varchar(64) not null,
    contact_name varchar(32) null,
    contact_phone varchar(20) null,
    status tinyint not null default 1 comment '1启用 0停用',
    create_time datetime not null default current_timestamp,
    update_time datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    key idx_merchant_status (status)
) engine = InnoDB default charset = utf8mb4 comment = '商户';

-- 2. 门店
create table if not exists store (
    id bigint not null auto_increment,
    merchant_id bigint not null,
    name varchar(64) not null,
    code varchar(32) null,
    phone varchar(20) null,
    province varchar(32) null,
    city varchar(32) null,
    district varchar(32) null,
    address varchar(255) not null,
    lng decimal(10, 6) not null comment 'GCJ-02 经度',
    lat decimal(10, 6) not null comment 'GCJ-02 纬度',
    delivery_radius_m int not null default 3000 comment '配送半径，米',
    min_delivery_amount decimal(10, 2) not null default 0.00,
    delivery_fee decimal(10, 2) not null default 6.00,
    packing_fee decimal(10, 2) not null default 1.00,
    business_status tinyint not null default 1 comment '1营业 0休息',
    open_time time null,
    close_time time null,
    status tinyint not null default 1 comment '1启用 0停用',
    create_time datetime not null default current_timestamp,
    update_time datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    unique key uk_store_code (code),
    key idx_store_merchant (merchant_id, status),
    key idx_store_geo (lng, lat)
) engine = InnoDB default charset = utf8mb4 comment = '门店';

-- 3. 商户账号绑定门店
alter table employee
    add column merchant_id bigint not null default 1 comment '商户ID' after id,
    add column store_id bigint not null default 1 comment '当前门店ID' after merchant_id,
    add key idx_employee_store (store_id, status),
    add key idx_employee_merchant (merchant_id, status);

-- 4. 交易与用户侧数据带 store_id
alter table orders
    add column store_id bigint not null default 1 comment '门店ID' after id,
    add key idx_orders_store_status (store_id, status, order_time);

alter table shopping_cart
    add column store_id bigint not null default 1 comment '门店ID' after id,
    add key idx_cart_user_store (user_id, store_id);

-- 5. 每店独立菜单：菜品/套餐/分类都按门店独立
alter table dish
    add column store_id bigint not null default 1 comment '门店ID' after id;
alter table dish drop index idx_dish_name;
alter table dish add unique key uk_dish_store_name (store_id, name);

alter table setmeal
    add column store_id bigint not null default 1 comment '门店ID' after id;
alter table setmeal drop index idx_setmeal_name;
alter table setmeal add unique key uk_setmeal_store_name (store_id, name);

alter table category
    add column store_id bigint not null default 1 comment '门店ID' after id;
alter table category drop index idx_category_name;
alter table category add unique key uk_category_store_name (store_id, name);

-- 6. AI 知识按门店隔离，0 表示全局知识
alter table ai_knowledge_chunk
    add column store_id bigint not null default 0 comment '门店ID，0=全局' after id,
    add key idx_chunk_store_model (store_id, embedding_model);

-- 7. 已有 store_id 的表补索引
alter table voucher
    add key idx_voucher_store_status (store_id, status);

-- 8. 基础商户/门店数据
insert into merchant (id, name, contact_name, contact_phone, status)
values (1, '真香餐饮管理有限公司', '管理员', '13800000000', 1)
on duplicate key update name = values(name);

insert into store
(id, merchant_id, name, code, phone, province, city, district, address, lng, lat,
 delivery_radius_m, min_delivery_amount, delivery_fee, packing_fee, business_status, open_time, close_time, status)
values
(1, 1, '真香小馆·金山店', 'JINSHAN', '0591-88000001', '福建省', '福州市', '仓山区',
 '金山街道金山大道 100 号', 119.274200, 26.047300, 3000, 20.00, 6.00, 1.00, 1, '10:00:00', '22:00:00', 1),
(2, 1, '真香小馆·台江店', 'TAIJIANG', '0591-88000002', '福建省', '福州市', '台江区',
 '上下杭历史文化街区 8 号', 119.313400, 26.052700, 2500, 20.00, 5.00, 1.00, 1, '10:00:00', '22:00:00', 1),
(3, 1, '真香小馆·仓山万达店', 'CANGSHAN', '0591-88000003', '福建省', '福州市', '仓山区',
 '浦上大道 276 号仓山万达广场', 119.283000, 26.030000, 3500, 25.00, 7.00, 1.00, 1, '10:00:00', '22:00:00', 1)
on duplicate key update name = values(name), address = values(address), lng = values(lng), lat = values(lat);

-- 9. 存量数据回填
update employee set merchant_id = 1, store_id = 1;
update orders set store_id = 1;
update shopping_cart set store_id = 1;
update dish set store_id = 1;
update setmeal set store_id = 1;
update category set store_id = 1;
update ai_knowledge_chunk set store_id = 0;
update review set store_id = 1 where store_id is null or store_id = 0;
update voucher set store_id = 1 where store_id is null or store_id = 0;
