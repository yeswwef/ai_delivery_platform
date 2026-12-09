-- P1：评测集从 20 条扩到 40 条（新增 20 条，均为可判定的业务问题）
insert ignore into ai_eval_case
(case_key, question, expected_intent, expected_tool, expected_keyword, category)
values
('menu_fish', '有什么鱼', 'menu', 'searchMenu', '鱼', '菜单'),
('menu_light', '推荐清淡的菜', 'menu', 'searchMenu', '清蒸', '菜单'),
('combo_2_50', '2人50元', 'combo', 'recommendCombo', '合计', '配餐'),
('combo_6_400', '6人400元吃辣', 'combo', 'recommendCombo', '合计', '配餐'),
('cart_more', '购物车还有什么', 'cart', 'getCart', '购物车', '购物车'),
('add_rice', '来一份米饭', 'add', 'addToCartPreview', '米饭', '加购'),
('order_number', '我的订单号是多少', 'order', 'getLatestOrder', '订单', '订单'),
('pay_how', '怎么支付', 'knowledge', 'ragAnswer', '支付', '知识'),
('refund_group', '团购券怎么退款', 'knowledge', 'ragAnswer', '退款', '知识'),
('invoice_how', '怎么开发票', 'knowledge', 'ragAnswer', '发票', '知识'),
('delivery_range', '配送范围多大', 'knowledge', 'ragAnswer', '配送', '知识'),
('business_hours', '营业时间到几点', 'knowledge', 'ragAnswer', '营业', '知识'),
('food_safety', '吃到异物', 'handoff', 'handoffToHuman', '人工', '售后'),
('complaint', '我要投诉', 'handoff', 'handoffToHuman', '人工', '售后'),
('coupon_expired', '券过期了怎么办', 'knowledge', 'ragAnswer', '过期', '知识'),
('identity_model2', '你用的什么模型', 'identity', '', 'DeepSeek', '基础'),
('group_verify', '团购券怎么核销', 'knowledge', 'ragAnswer', '核销', '知识'),
('greeting', '你好', 'agent', '', '你好', '基础'),
('delivery_time', '多久能送到', 'knowledge', 'ragAnswer', '配送', '知识'),
('order_latest2', '我的订单到哪了', 'order', 'getLatestOrder', '订单', '订单');
