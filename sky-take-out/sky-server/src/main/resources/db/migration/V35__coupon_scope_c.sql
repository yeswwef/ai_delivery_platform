-- C 方案：平台通用券 + 门店券
-- 1. 用户券增加领取时的范围快照，允许通用券不绑门店
-- 2. 模板的 ALL 统一为 PLATFORM，store_id 置空
-- 3. 已领取的通用券同步解除门店绑定

alter table coupon_template modify store_id bigint null;
alter table user_coupon add column scope varchar(20) null after store_id;

update user_coupon c join coupon_template t on c.template_id = t.id
set c.scope = t.scope;

update coupon_template
set scope = 'PLATFORM', store_id = null
where scope = 'ALL' or store_id = 0;

update user_coupon c join coupon_template t on c.template_id = t.id
set c.scope = 'PLATFORM', c.store_id = null
where t.scope = 'PLATFORM';

alter table user_coupon modify store_id bigint null;
