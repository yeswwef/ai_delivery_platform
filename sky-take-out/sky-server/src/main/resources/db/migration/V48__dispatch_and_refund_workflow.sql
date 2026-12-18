-- 第一版派单/退款状态机：配送任务增加“商家呼叫骑手时间”，退款申请记录门店
ALTER TABLE delivery_task ADD COLUMN called_at datetime NULL COMMENT '商家呼叫骑手时间' AFTER delivery_fee;

ALTER TABLE agent_refund_request ADD COLUMN store_id bigint NULL COMMENT '门店ID' AFTER user_id;
UPDATE agent_refund_request r JOIN orders o ON o.id = r.order_id
SET r.store_id = o.store_id
WHERE r.store_id IS NULL;
CREATE INDEX idx_refund_store_status ON agent_refund_request (store_id, status);
