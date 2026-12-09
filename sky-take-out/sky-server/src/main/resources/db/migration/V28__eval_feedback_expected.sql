-- V28: 修正反馈转评测的期望值（“推荐招牌菜”现在走菜单工具）
update ai_eval_case
set expected_intent = 'menu', expected_tool = 'searchMenu'
where case_key = 'feedback_1';
