-- 多门店：门店详情与别名
alter table store add column description varchar(255) null after address;

create table store_alias (
    id bigint not null auto_increment primary key,
    store_id bigint not null,
    alias varchar(50) not null,
    key idx_store_alias_alias (alias),
    key idx_store_alias_store (store_id)
) engine=InnoDB default charset=utf8mb4;

insert into store_alias (store_id, alias) values
(1, '金山'), (1, '金山店'), (1, '金山大道'), (1, '金山大道店'),
(2, '台江'), (2, '台江店'), (2, '上下杭'), (2, '上下杭店'),
(3, '仓山'), (3, '仓山店'), (3, '仓山万达'), (3, '万达'), (3, '万达店');

update store set description = '金山社区店，家常小炒与牛蛙' where id = 1;
update store set description = '上下杭景区店，轻食与福州风味' where id = 2;
update store set description = '仓山万达店，烤肉与轻食' where id = 3;
