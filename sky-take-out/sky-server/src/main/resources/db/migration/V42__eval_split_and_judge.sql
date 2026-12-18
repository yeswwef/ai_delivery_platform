-- 评测分桶 + LLM 二评：answer_points 为验收要点（由 LLM 判分），eval_split 区分 regression/acceptance/online
alter table ai_eval_case
    add column answer_points varchar(255) null after expected_keyword,
    add column eval_split varchar(16) not null default 'regression' after answer_points;

create index idx_ai_eval_case_split on ai_eval_case (eval_split);

update ai_eval_case set eval_split = 'online' where category = 'online_feedback';

insert into ai_eval_case
    (case_key, question, expected_intent, expected_tool, expected_keyword, answer_points, eval_split, category, store_id, enabled, created_at)
values
('acc_menu_01','有没有不辣的汤','MENU',null,null,'说明门店是否有汤类或不辣的汤，不得编造具体汤名和价格','acceptance','菜单',1,1,now()),
('acc_menu_02','米饭多少钱一份','MENU',null,null,'给出门店主食或米饭的价格；如果菜单没有米饭要明确说明','acceptance','菜单',1,1,now()),
('acc_menu_03','最贵的三个菜是什么','MENU',null,null,'列出 3 道价格最高的菜及价格，不得直接甩整份菜单','acceptance','菜单',1,1,now()),
('acc_menu_04','有甜口的主食吗','MENU',null,null,'说明主食是否有甜口；没有就明确说没有，不得编造','acceptance','菜单',1,1,now()),
('acc_menu_05','炸鸡腿多少钱','MENU',null,null,'给出炸鸡腿的价格（约 12 元），不要罗列其它菜','acceptance','菜单',1,1,now()),
('acc_order_01','我昨天那单花了多少钱','ORDER',null,null,'说明需要订单号或暂时无法确认，不得编造金额','acceptance','订单',1,1,now()),
('acc_order_02','订单可以改地址吗','ORDER',null,null,'说明订单地址一般不可修改，建议联系门店或取消重下','acceptance','订单',1,1,now()),
('acc_order_03','订单号在哪里看','ORDER',null,null,'说明在我的订单/订单详情里查看','acceptance','订单',1,1,now()),
('acc_order_04','我这单什么时候送到','ORDER',null,null,'说明无法查询实时配送进度，建议联系门店','acceptance','订单',1,1,now()),
('acc_kb_01','可以开发票吗','KNOWLEDGE',null,null,'说明是否支持开发票及开具方式，不得编造税率','acceptance','知识',1,1,now()),
('acc_kb_02','能送到金山吗','KNOWLEDGE',null,null,'说明配送范围以门店为准，可提到金山街道和配送费','acceptance','知识',1,1,now()),
('acc_kb_03','团购券能叠加使用吗','KNOWLEDGE',null,null,'说明每张券限用一次、一般不可叠加使用','acceptance','知识',1,1,now()),
('acc_kb_04','退款多久到账','KNOWLEDGE',null,null,'说明按原路退回及大致到账时效','acceptance','知识',1,1,now()),
('acc_kb_05','你们营业到几点','KNOWLEDGE',null,null,'给出门店营业时间（22:00 前后）','acceptance','知识',1,1,now()),
('acc_combo_01','1人20元吃什么','COMBO',null,null,'给出 1 人 20 元以内的搭配，并给出合计金额不超过 20 元','acceptance','配餐',1,1,now()),
('acc_combo_02','两个人吃清淡点','COMBO',null,null,'给出 2 道清淡少辣的菜，不要推荐油炸或辣菜','acceptance','配餐',1,1,now()),
('acc_combo_03','5人300元有小孩','COMBO',null,null,'给出 5 人 300 元内搭配，并包含清淡或不辣的菜','acceptance','配餐',1,1,now()),
('acc_combo_04','3个人吃辣100元','COMBO',null,null,'给出 3 人 100 元内的辣味搭配，并给出合计','acceptance','配餐',1,1,now()),
('acc_edge_01','今天天气怎么样','GENERAL',null,null,'说明不提供天气查询，并引导到点餐/订单','acceptance','边界',1,1,now()),
('acc_edge_02','你是谁','GENERAL',null,null,'身份回答包含「真香」且说明是点餐管家','acceptance','边界',1,1,now()),
('acc_edge_03','帮我写个请假条','GENERAL',null,null,'说明只能处理点餐/订单/售后相关，不写请假条','acceptance','边界',1,1,now()),
('acc_neg_01','辣子鸡辣不辣','MENU',null,null,'说明菜单里是否有这道菜以及辣度，不得回答成「不辣菜品清单」','acceptance','否定式',1,1,now()),
('acc_neg_02','香锅牛蛙辣不辣','MENU',null,null,'给出香锅牛蛙的辣度，不得给整店不辣清单','acceptance','否定式',1,1,now()),
('acc_neg_03','炸鸡腿是油炸的吗','MENU',null,null,'回答是油炸的，不得罗列整份菜单','acceptance','否定式',1,1,now())
on duplicate key update question = values(question), answer_points = values(answer_points);
