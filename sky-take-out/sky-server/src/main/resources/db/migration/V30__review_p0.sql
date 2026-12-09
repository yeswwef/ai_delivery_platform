-- V30: 点评功能 B 方案 P0
create table if not exists review (
    id bigint not null auto_increment,
    order_id bigint not null,
    user_id bigint not null,
    store_id bigint not null default 1,
    star tinyint not null,
    tags_json varchar(500) null,
    content varchar(1000) null,
    anonymous tinyint not null default 0,
    status varchar(20) not null default 'PENDING',
    audit_reason varchar(255) null,
    helpful_count int not null default 0,
    created_at datetime not null default current_timestamp,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    unique key uk_review_order (order_id),
    key idx_review_store (store_id, status, created_at),
    key idx_review_user (user_id, created_at)
) engine = InnoDB default charset = utf8mb4;

create table if not exists review_image (
    id bigint not null auto_increment,
    review_id bigint not null,
    url varchar(500) not null,
    sort int not null default 0,
    created_at datetime not null default current_timestamp,
    primary key (id),
    key idx_review_image_review (review_id, sort)
) engine = InnoDB default charset = utf8mb4;

create table if not exists review_reply (
    id bigint not null auto_increment,
    review_id bigint not null,
    merchant_id bigint null,
    content varchar(500) not null,
    created_at datetime not null default current_timestamp,
    primary key (id),
    unique key uk_review_reply_review (review_id)
) engine = InnoDB default charset = utf8mb4;

create table if not exists review_appeal (
    id bigint not null auto_increment,
    review_id bigint not null,
    applicant_type varchar(20) not null,
    applicant_id bigint not null,
    reason varchar(500) not null,
    status varchar(20) not null default 'PENDING',
    result varchar(500) null,
    created_at datetime not null default current_timestamp,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    key idx_review_appeal_review (review_id, status)
) engine = InnoDB default charset = utf8mb4;

create table if not exists review_helpful (
    id bigint not null auto_increment,
    review_id bigint not null,
    user_id bigint not null,
    created_at datetime not null default current_timestamp,
    primary key (id),
    unique key uk_review_helpful (review_id, user_id)
) engine = InnoDB default charset = utf8mb4;

create table if not exists review_summary (
    id bigint not null auto_increment,
    target_type varchar(20) not null,
    target_id bigint not null,
    summary text null,
    positive_json text null,
    negative_json text null,
    quote_review_ids_json text null,
    review_count int not null default 0,
    avg_star decimal(3, 2) null,
    version int not null default 0,
    updated_at datetime not null default current_timestamp on update current_timestamp,
    primary key (id),
    unique key uk_review_summary_target (target_type, target_id)
) engine = InnoDB default charset = utf8mb4;
