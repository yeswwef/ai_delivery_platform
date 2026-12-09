-- P1：补齐 V10 中与旧用例重复的两条，确保评测集 40 条
insert ignore into ai_eval_case
(case_key, question, expected_intent, expected_tool, expected_keyword, category)
values
('business_hours2', '门店几点营业', 'knowledge', 'ragAnswer', '营业', '知识'),
('food_safety2', '食品有异味怎么办', 'handoff', 'handoffToHuman', '人工', '售后');
