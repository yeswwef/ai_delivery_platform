-- P1：问候用例按当前 Agent 路由修正
update ai_eval_case set expected_intent = 'agent', expected_tool = '', expected_keyword = '你好'
where case_key = 'hello';
