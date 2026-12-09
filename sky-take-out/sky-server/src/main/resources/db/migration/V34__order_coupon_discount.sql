alter table orders
    add column user_coupon_id bigint null after amount,
    add column total_amount decimal(10, 2) null after amount,
    add column discount_amount decimal(10, 2) not null default 0.00 after total_amount;

alter table user_coupon
    add index idx_user_coupon_order (order_id);
