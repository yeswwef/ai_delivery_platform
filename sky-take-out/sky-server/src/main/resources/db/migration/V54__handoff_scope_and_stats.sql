-- 第四步人工客服：按商户/门店分配服务范围 + 绩效质检统计
create table if not exists handoff_agent_scope
(
    id          bigint   not null auto_increment comment '主键',
    employee_id bigint   not null comment '客服员工ID',
    merchant_id bigint   null comment '服务商户ID',
    store_id    bigint   null comment '服务门店ID',
    created_at  datetime not null default current_timestamp comment '创建时间',
    primary key (id),
    key idx_handoff_scope_employee (employee_id),
    key idx_handoff_scope_merchant (merchant_id),
    key idx_handoff_scope_store (store_id)
) engine = InnoDB
  default charset = utf8mb4
  comment = '人工客服服务范围（无记录=全局客服）';

alter table handoff_ticket
    add index idx_handoff_closed_stat (status, closed_at, agent_id, rating);
