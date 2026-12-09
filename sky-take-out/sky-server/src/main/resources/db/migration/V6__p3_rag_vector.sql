-- P3.2 向量 RAG：知识分块增加向量列 + 补充售后/团购券规则
ALTER TABLE ai_knowledge_chunk
    ADD COLUMN embedding MEDIUMTEXT NULL COMMENT '向量（逗号分隔 float）',
    ADD COLUMN embedding_model VARCHAR(64) NULL COMMENT '生成向量的模型',
    ADD COLUMN content_hash CHAR(32) NULL COMMENT '正文 MD5，判断是否需要重建',
    ADD COLUMN embedded_at DATETIME NULL COMMENT '最近一次向量化时间';

CREATE INDEX idx_ai_chunk_embedding_model ON ai_knowledge_chunk (embedding_model);

INSERT INTO ai_knowledge_chunk (title, content, keywords) VALUES
('食品安全与售后', '如果餐品有异味、异物，或食用后出现不适，请保留餐品、订单号和照片，先在订单页发起售后，AI 会转人工核实；不要自行承诺赔偿金额。', '食品安全,异味,异物,不舒服,拉肚子,售后'),
('团购券退款与过期', '团购券未核销且在有效期内可申请退款；已核销、已过期或已使用部分权益的券不支持直接退款，需要人工审核。', '团购券,退款,过期,核销,未使用'),
('配送超时与撒漏', '配送超时、汤汁撒漏、少送餐具等问题，先核对订单备注和骑手电话；确认异常后可在订单页申请售后或让 AI 转人工登记。', '配送超时,撒漏,少送,骑手,售后'),
('发票与抬头', '需要发票时，在订单备注里填写抬头和税号，或联系商家补开；AI 不直接开票，只记录需求并转人工。', '发票,抬头,税号,开票,报销');
