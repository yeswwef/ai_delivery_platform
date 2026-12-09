-- P3 AI 客服/点餐助手（最小可用）
CREATE TABLE IF NOT EXISTS ai_conversation (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id      BIGINT      NOT NULL,
    title        VARCHAR(80) NOT NULL DEFAULT '新会话',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_ai_conv_user (user_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_message (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT      NOT NULL,
    role            VARCHAR(16) NOT NULL,
    content         TEXT        NOT NULL,
    sources_json    TEXT        NULL,
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ai_msg_conv (conversation_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_tool_call (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT      NOT NULL,
    message_id      BIGINT      NULL,
    tool_name       VARCHAR(64) NOT NULL,
    request_json    TEXT        NULL,
    response_json   TEXT        NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'SUCCESS',
    latency_ms      INT         NULL,
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ai_tool_conv (conversation_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_knowledge_chunk (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    title      VARCHAR(120) NOT NULL,
    content    TEXT         NOT NULL,
    keywords   VARCHAR(255) NOT NULL DEFAULT '',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO ai_knowledge_chunk (title, content, keywords) VALUES
('配送范围与时间', '配送范围约 3 公里，配送费 6 元，预计 30-40 分钟送达；高峰期可能延迟。', '配送,范围,时间,运费,多久'),
('退款规则', '商家未接单可直接取消；已接单请联系商家协商；团购券未核销可在有效期内申请退款。', '退款,取消,退单,售后'),
('发票说明', '需要发票请在订单备注中说明抬头和税号，或联系商家补开。', '发票,抬头,税号'),
('营业时间', '门店营业时间为 10:00-22:00，深夜时段以门店实际接单为准。', '营业,时间,几点,关门'),
('团购券使用', '团购券到店出示二维码核销，每张券限用一次；未核销过期可申请退款。', '团购,券,核销,二维码,过期'),
('优惠活动', '满 30 减 8，新客再减 5；具体以结算页为准。', '优惠,满减,新客,活动'),
('招牌菜品', '招牌有馋嘴牛蛙、香锅牛蛙、金汤酸菜牛蛙；不吃辣可选清蒸鲈鱼、儿童蒸蛋。', '招牌,推荐,牛蛙,不辣,儿童'),
('下单流程', '选菜加入购物车，去结算确认地址和备注，提交订单后模拟支付即可。', '下单,结算,支付,流程');
