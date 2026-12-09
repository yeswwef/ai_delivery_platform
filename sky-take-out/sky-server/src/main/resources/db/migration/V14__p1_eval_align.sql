-- P1：让评测问题与知识型固定回答的工具口径一致
update ai_eval_case set question = '推荐清蒸鱼', expected_keyword = '清蒸'
where case_key = 'menu_light';
update ai_eval_case set expected_tool = ''
where case_key in ('pay_how', 'coupon_expired', 'business_hours2');
