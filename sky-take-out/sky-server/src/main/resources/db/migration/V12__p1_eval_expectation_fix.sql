-- P1：修正评测口径（与当前 Agent 路由一致），不改变 40 条规模
update ai_eval_case set expected_keyword = '清蒸' where case_key = 'menu_light';
update ai_eval_case set expected_intent = 'handoff', expected_tool = 'handoffToHuman', expected_keyword = '人工'
where case_key = 'food_safety';
update ai_eval_case set expected_keyword = '天气' where case_key = 'weather';
