-- P2 团购：套餐扩展、团购订单、券与核销
-- 依赖：MySQL 8.0，已有 sky_take_out 基础表

ALTER TABLE setmeal
    ADD COLUMN channel VARCHAR(16) NOT NULL DEFAULT 'OUTER' COMMENT 'OUTER 外卖套餐 / GROUP 团购套餐',
    ADD COLUMN original_price DECIMAL(10, 2) NULL COMMENT '划线价',
    ADD COLUMN valid_days INT NOT NULL DEFAULT 30 COMMENT '券有效期天数',
    ADD COLUMN use_rules VARCHAR(500) NULL COMMENT '使用规则',
    ADD COLUMN stock INT NOT NULL DEFAULT 0 COMMENT '团购库存',
    ADD COLUMN sold INT NOT NULL DEFAULT 0 COMMENT '已售数量';

ALTER TABLE orders
    ADD COLUMN biz_type TINYINT NOT NULL DEFAULT 1 COMMENT '1 外卖 2 团购';

CREATE INDEX idx_setmeal_channel_status ON setmeal (channel, status);
CREATE INDEX idx_orders_biz_status ON orders (biz_type, status);

CREATE TABLE voucher (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL,
    setmeal_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    status VARCHAR(16) NOT NULL DEFAULT 'UNUSED' COMMENT 'UNUSED/USED/EXPIRED/REFUNDED',
    valid_start DATETIME NOT NULL,
    valid_end DATETIME NOT NULL,
    used_at DATETIME NULL,
    used_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_voucher_code (code),
    UNIQUE KEY uk_voucher_order (order_id),
    KEY idx_voucher_user_status (user_id, status),
    KEY idx_voucher_setmeal (setmeal_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '团购券';

CREATE TABLE voucher_verify_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    voucher_id BIGINT NULL,
    code VARCHAR(32) NOT NULL,
    store_id BIGINT NOT NULL DEFAULT 1,
    operator_id BIGINT NULL,
    result VARCHAR(16) NOT NULL COMMENT 'SUCCESS/FAIL',
    message VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_verify_code (code),
    KEY idx_verify_time (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '团购券核销日志';

CREATE TABLE idempotency_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    idem_key VARCHAR(64) NOT NULL,
    biz_type VARCHAR(32) NOT NULL,
    biz_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_idem_key (idem_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '幂等记录';

CREATE TABLE outbox_event (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_type VARCHAR(64) NOT NULL,
    aggregate_id BIGINT NOT NULL,
    payload TEXT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'NEW',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at DATETIME NULL,
    PRIMARY KEY (id),
    KEY idx_outbox_status (status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '事务消息 Outbox';

-- 团购演示套餐（复用现有菜品和图片）
INSERT INTO setmeal
(id, category_id, name, price, status, description, image, create_time, update_time, create_user, update_user,
 channel, original_price, valid_days, use_rules, stock, sold)
VALUES
(40, 13, '双人牛蛙套餐', 98.00, 1,
 '馋嘴牛蛙 + 香锅牛蛙 + 米饭×2，2 人分享刚好',
 'https://java-ai-cjy666.oss-cn-beijing.aliyuncs.com/4265aaee-a2b7-4ae2-9dd7-8bb44b3c9a43.png',
 NOW(), NOW(), 1, 1, 'GROUP', 168.00, 30, '到店出示券码核销；周末通用；不与店内其他优惠同享', 100, 0),
(41, 15, '四人轻食聚餐套餐', 168.00, 1,
 '清蒸鲈鱼 + 时蔬 + 米饭×4，适合 3–4 人',
 'https://java-ai-cjy666.oss-cn-beijing.aliyuncs.com/fe7a98b1-0bb8-478f-b762-9a5de3422b17.png',
 NOW(), NOW(), 1, 1, 'GROUP', 268.00, 30, '到店出示券码核销；需提前 2 小时预约；节假日通用', 50, 0),
(42, 13, '招牌牛蛙单人餐', 59.00, 1,
 '金汤酸菜牛蛙 + 米饭，一人食工作餐',
 'https://java-ai-cjy666.oss-cn-beijing.aliyuncs.com/5881b261-1dc1-40f8-80c4-254665800310.png',
 NOW(), NOW(), 1, 1, 'GROUP', 90.00, 15, '到店出示券码核销；仅限堂食；有效期 15 天', 200, 0);

INSERT INTO setmeal_dish (setmeal_id, dish_id, name, price, copies)
VALUES
(40, 64, '馋嘴牛蛙', 88.00, 1),
(40, 63, '香锅牛蛙', 88.00, 1),
(40, 49, '米饭', 2.00, 2),
(41, 58, '清蒸鲈鱼', 98.00, 1),
(41, 54, '清炒小油菜', 18.00, 1),
(41, 56, '清炒西兰花', 18.00, 1),
(41, 49, '米饭', 2.00, 4),
(42, 62, '金汤酸菜牛蛙', 88.00, 1),
(42, 49, '米饭', 2.00, 1);
