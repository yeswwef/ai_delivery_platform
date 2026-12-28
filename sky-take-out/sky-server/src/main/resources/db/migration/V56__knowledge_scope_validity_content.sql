-- V56：AI 知识库商户/门店隔离、有效期管理与内容扩充
-- 1) 文档表增加商户/门店作用域 + 有效期；
-- 2) 知识块表增加 merchant_id（store_id 已于 V31 增加，valid_from/valid_to 已于 V43 增加）；
-- 3) 新增菜品属性、商户级、门店级及冬季活动（带有效期）知识。

ALTER TABLE ai_knowledge_doc
    ADD COLUMN merchant_id BIGINT NOT NULL DEFAULT 0 COMMENT '商户ID，0=平台全局' AFTER chunk_count,
    ADD COLUMN store_id BIGINT NOT NULL DEFAULT 0 COMMENT '门店ID，0=商户级/全局' AFTER merchant_id,
    ADD COLUMN valid_from DATETIME NULL COMMENT '生效开始时间，NULL=立即生效' AFTER store_id,
    ADD COLUMN valid_to DATETIME NULL COMMENT '生效结束时间，NULL=长期有效' AFTER valid_from,
    ADD KEY idx_doc_scope (merchant_id, store_id);

ALTER TABLE ai_knowledge_chunk
    ADD COLUMN merchant_id BIGINT NOT NULL DEFAULT 0 COMMENT '商户ID，0=平台全局' AFTER store_id,
    ADD KEY idx_chunk_scope (merchant_id, store_id);

-- 全局：菜品做法与食材知识（6 块）
INSERT INTO ai_knowledge_doc (title, filename, content_type, status, chunk_count, merchant_id, store_id, valid_from, valid_to, created_at, updated_at)
VALUES ('07_菜品做法与食材知识', '07_dish_attributes_kb.md', 'text/markdown', 'READY', 6, 0, 0, NULL, NULL, now(), now());
SET @d7 := LAST_INSERT_ID();
INSERT INTO ai_knowledge_chunk (store_id, merchant_id, doc_id, title, content, keywords, created_at) VALUES
(0, 0, @d7, '07_菜品做法与食材知识 #1 - 辣度与口味',
 '问：菜品辣度和口味怎么查？答：菜品详情维护了辣度（0不辣、1微辣、2中辣、3特辣）、烹饪方式、是否油炸、主要食材和口味标签（如清淡、咸鲜、甜、酸、辣）。点餐页会按这些属性展示，AI 点餐也会用它们筛选；未标注的以商品详情和门店实际为准。',
 '辣度,口味,微辣,中辣,特辣,不辣,清淡,咸鲜,菜品属性,忌口', now()),
(0, 0, @d7, '07_菜品做法与食材知识 #2 - 是否油炸',
 '问：怎么知道菜品是不是油炸的？答：菜品资料中有“是否油炸”和“烹饪方式”字段（炸、煎、蒸、烤、煮、炖、灼、炒、拌、烧、饮等）。询问“有哪些油炸类的菜”“有没有不辣的菜”时，可按这些字段筛选；如果某道菜未维护字段，应以商品详情和门店工作人员确认结果为准。',
 '油炸,烹饪方式,做法,炸,煎,蒸,烤,煮,炒,拌,烧', now()),
(0, 0, @d7, '07_菜品做法与食材知识 #3 - 食材与做法',
 '问：菜品用了什么食材、怎么做的？答：菜品描述通常会列出主要原料或配料，例如鱼类菜品会标注鱼、酸菜等配料；具体做法以门店实际出餐为准。菜单价格、份量和配方如有调整，以当前选中的门店菜单为准，不同门店的菜单是独立维护的。',
 '食材,原料,配料,做法,配方,菜单,门店菜单', now()),
(0, 0, @d7, '07_菜品做法与食材知识 #4 - 过敏原与忌口',
 '问：有过敏或忌口怎么办？答：菜品详情会展示主要原料，但不能保证覆盖所有过敏原；严重过敏或特殊忌口请在下单前联系商家确认。AI 点餐只能按资料中的食材和口味标签辅助筛选，不能替代商家的配料核实。',
 '过敏,过敏原,忌口,特殊饮食,配料,食材,联系商家', now()),
(0, 0, @d7, '07_菜品做法与食材知识 #5 - 售罄与停售',
 '问：为什么有的菜点不了？答：菜品显示停售、售罄或已下架时无法加入购物车；库存和售卖状态以当前门店页面为准。可换一道同类菜品，或等待门店重新上架。',
 '售罄,停售,下架,点不了,卖完了,缺货,库存', now()),
(0, 0, @d7, '07_菜品做法与食材知识 #6 - 现点现做与出餐',
 '问：现做菜品要等多久？答：现点现做的菜品需要备餐时间，高峰期或复杂菜品会稍慢；订单预计送达时间会显示在结算页和订单详情，请以页面为准。',
 '现做,现点现做,出餐,备餐,等待,预计送达,配送时间', now());
UPDATE ai_knowledge_doc SET chunk_count = 6 WHERE id = @d7;

-- 商户级（merchant_id=1，store_id=0）：金山蜀味牛蛙餐饮商户说明（2 块）
INSERT INTO ai_knowledge_doc (title, filename, content_type, status, chunk_count, merchant_id, store_id, valid_from, valid_to, created_at, updated_at)
VALUES ('08_金山蜀味牛蛙餐饮商户说明', '08_jinshan_merchant_kb.md', 'text/markdown', 'READY', 2, 1, 0, NULL, NULL, now(), now());
SET @d8 := LAST_INSERT_ID();
INSERT INTO ai_knowledge_chunk (store_id, merchant_id, doc_id, title, content, keywords, created_at) VALUES
(0, 1, @d8, '08_金山蜀味牛蛙餐饮商户说明 #1 - 品牌与门店',
 '问：金山蜀味牛蛙餐饮有哪些门店和特色？答：金山蜀味牛蛙餐饮旗下门店为金山蜀味牛蛙馆，位于福州市仓山区金山街道金山大道100号，主营川湘菜，牛蛙、烤鱼与家常小炒现点现做；营业时间10:00-22:00、配送费6元、起送20元（以页面实时展示为准）。',
 '金山蜀味牛蛙餐饮,金山蜀味牛蛙馆,金山大道,牛蛙,川湘菜,烤鱼,营业时间', now()),
(0, 1, @d8, '08_金山蜀味牛蛙餐饮商户说明 #2 - 服务规则',
 '问：金山蜀味牛蛙餐饮的开票、退款和团购规则有什么特别说明？答：发票、退款、团购核销与配送费用均按平台统一规则执行，具体到店或外卖政策以订单页面、门店页面和人工客服核实为准。本说明为商户级知识，只适用于金山蜀味牛蛙餐饮旗下门店。',
 '商户,发票,退款,团购,配送费,服务规则,金山蜀味牛蛙,门店政策', now());
UPDATE ai_knowledge_doc SET chunk_count = 2 WHERE id = @d8;

-- 门店级（merchant_id=8，store_id=2）：台江鲜味食堂（2 块）
INSERT INTO ai_knowledge_doc (title, filename, content_type, status, chunk_count, merchant_id, store_id, valid_from, valid_to, created_at, updated_at)
VALUES ('09_台江鲜味食堂门店特色', '09_taijiang_store_kb.md', 'text/markdown', 'READY', 2, 8, 2, NULL, NULL, now(), now());
SET @d9 := LAST_INSERT_ID();
INSERT INTO ai_knowledge_chunk (store_id, merchant_id, doc_id, title, content, keywords, created_at) VALUES
(2, 8, @d9, '09_台江鲜味食堂门店特色 #1 - 门店信息',
 '问：台江鲜味食堂在哪里、几点营业？答：台江鲜味食堂位于福州市台江区上下杭历史文化街区8号，主营闽味海鲜与轻食简餐；营业时间10:00-22:00，配送费5元、起送20元（以门店页面实时展示为准）。',
 '台江鲜味食堂,台江店,上下杭,地址,营业时间,配送费,起送', now()),
(2, 8, @d9, '09_台江鲜味食堂门店特色 #2 - 在售菜品',
 '问：台江鲜味食堂有哪些特色菜？答：门店在售菜品包括藜麦时蔬碗、香煎豆腐蔬菜碗、番茄浓汤、白灼鲜虾、海鲜炒饭、冰镇酸梅饮等；菜品、价格和库存以台江鲜味食堂当日菜单为准。',
 '台江鲜味食堂,台江店,藜麦时蔬碗,香煎豆腐蔬菜碗,番茄浓汤,白灼鲜虾,海鲜炒饭,酸梅饮,特色菜', now());
UPDATE ai_knowledge_doc SET chunk_count = 2 WHERE id = @d9;

-- 门店级（merchant_id=2，store_id=12）：晨光咖啡·农大店（2 块）
INSERT INTO ai_knowledge_doc (title, filename, content_type, status, chunk_count, merchant_id, store_id, valid_from, valid_to, created_at, updated_at)
VALUES ('10_晨光咖啡农大店门店指南', '10_chenguang_coffee_store_kb.md', 'text/markdown', 'READY', 2, 2, 12, NULL, NULL, now(), now());
SET @d10 := LAST_INSERT_ID();
INSERT INTO ai_knowledge_chunk (store_id, merchant_id, doc_id, title, content, keywords, created_at) VALUES
(12, 2, @d10, '10_晨光咖啡农大店门店指南 #1 - 位置与营业',
 '问：晨光咖啡·农大店在哪里、几点营业？答：晨光咖啡·农大店位于福州市仓山区上下店路15号东门美食街12号，营业时间07:30-22:30，配送费4元、起送15元，主营现磨精品咖啡与手工烘焙（以门店页面实时展示为准）。',
 '晨光咖啡,农大店,咖啡,位置,地址,营业时间,配送费,起送', now()),
(12, 2, @d10, '10_晨光咖啡农大店门店指南 #2 - 招牌菜品',
 '问：晨光咖啡·农大店有什么推荐？答：经典咖啡包括美式咖啡、拿铁咖啡、生椰拿铁、澳白、卡布奇诺；特调与烘焙包括焦糖玛奇朵、香草风味拿铁、冰摇柠檬茶、原味可颂、巧克力麦芬等；价格以门店菜单为准。',
 '晨光咖啡,生椰拿铁,美式咖啡,拿铁,澳白,卡布奇诺,原味可颂,巧克力麦芬,推荐', now());
UPDATE ai_knowledge_doc SET chunk_count = 2 WHERE id = @d10;

-- 全局 + 有效期：2026 冬季活动公告（2 块，2026-12-20 ~ 2027-02-28 生效）
INSERT INTO ai_knowledge_doc (title, filename, content_type, status, chunk_count, merchant_id, store_id, valid_from, valid_to, created_at, updated_at)
VALUES ('11_2026冬季活动公告', '11_winter_2026_campaign_kb.md', 'text/markdown', 'READY', 2, 0, 0, '2026-12-20 00:00:00', '2027-02-28 23:59:59', now(), now());
SET @d11 := LAST_INSERT_ID();
INSERT INTO ai_knowledge_chunk (store_id, merchant_id, doc_id, title, content, keywords, created_at, valid_from, valid_to) VALUES
(0, 0, @d11, '11_2026冬季活动公告 #1 - 暖冬推荐',
 '问：现在有什么冬季活动或暖冬推荐？答：2026年12月20日至2027年2月28日冬季期间，平台推荐热饮、汤类、暖食类商品，具体参与门店和商品以结算页与门店菜单为准。活动信息具有有效期，过期后不再作为回答依据。',
 '冬季,暖冬,活动,热饮,暖食,汤类,推荐,2026,2027', now(), '2026-12-20 00:00:00', '2027-02-28 23:59:59'),
(0, 0, @d11, '11_2026冬季活动公告 #2 - 元旦营业提示',
 '问：元旦期间营业和配送会有变化吗？答：2027年1月1日元旦期间，部分门店可能调整营业时间或配送时效；下单前请以门店页面展示的营业状态、起送价和配送费为准，配送时间以页面预估为准。',
 '元旦,2027,营业时间,配送,配送时效,放假,公告', now(), '2026-12-20 00:00:00', '2027-02-28 23:59:59');
UPDATE ai_knowledge_doc SET chunk_count = 2 WHERE id = @d11;
