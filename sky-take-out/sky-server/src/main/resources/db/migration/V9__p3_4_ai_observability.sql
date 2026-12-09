-- P3.4 AI 可观测、反馈与评测
create table if not exists ai_run (
  id bigint not null auto_increment,
  conversation_id bigint null,
  message_id bigint null,
  user_id bigint null,
  intent varchar(40) null,
  tool_name varchar(80) null,
  mode varchar(20) null,
  model varchar(80) null,
  rag_used tinyint not null default 0,
  tool_count int not null default 0,
  latency_ms int not null default 0,
  first_token_ms int not null default 0,
  prompt_tokens int not null default 0,
  completion_tokens int not null default 0,
  status varchar(20) not null default 'SUCCESS',
  error_message varchar(500) null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  key idx_ai_run_created (created_at),
  key idx_ai_run_conv (conversation_id)
) engine=InnoDB default charset=utf8mb4;

alter table ai_tool_call
  add column run_id bigint null after message_id,
  add key idx_ai_tool_run (run_id);

create table if not exists ai_feedback (
  id bigint not null auto_increment,
  run_id bigint null,
  conversation_id bigint null,
  message_id bigint null,
  user_id bigint null,
  rating varchar(20) not null,
  comment varchar(500) null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  key idx_ai_feedback_run (run_id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists ai_eval_case (
  id bigint not null auto_increment,
  case_key varchar(80) not null,
  question varchar(300) not null,
  expected_intent varchar(40) null,
  expected_tool varchar(80) null,
  expected_keyword varchar(120) null,
  category varchar(40) null,
  enabled tinyint not null default 1,
  created_at datetime not null default current_timestamp,
  primary key (id),
  unique key uk_ai_eval_case_key (case_key)
) engine=InnoDB default charset=utf8mb4;

create table if not exists ai_eval_run (
  id bigint not null auto_increment,
  run_no varchar(40) not null,
  total int not null default 0,
  passed int not null default 0,
  score decimal(5,2) not null default 0,
  detail_json mediumtext null,
  created_at datetime not null default current_timestamp,
  primary key (id),
  unique key uk_ai_eval_run_no (run_no)
) engine=InnoDB default charset=utf8mb4;

insert ignore into ai_eval_case
(case_key, question, expected_intent, expected_tool, expected_keyword, category)
values
('identity', '你是什么模型', 'identity', '', '真香', '基础'),
('combo_100_no_spicy', '3人100元不吃辣', 'combo', 'recommendCombo', '合计', '配餐'),
('combo_200', '4人200元吃辣', 'combo', 'recommendCombo', '合计', '配餐'),
('signature', '推荐招牌菜', 'menu', 'searchMenu', '招牌', '菜单'),
('order_latest', '我的订单到哪了', 'order', 'getLatestOrder', '订单', '订单'),
('cart_list', '购物车里有什么', 'cart', 'getCart', '购物车', '购物车'),
('add_one', '来一份炸鸡腿', 'add', 'addToCartPreview', '炸鸡腿', '加购'),
('place_order', '下单', 'orderConfirm', 'previewOrder', '合计', '下单'),
('delivery_fee', '配送费多少', 'knowledge', 'ragAnswer', '配送', '知识'),
('group_coupon', '团购券怎么用', 'knowledge', 'ragAnswer', '团购券', '知识'),
('invoice', '发票怎么开', 'knowledge', 'ragAnswer', '发票', '知识'),
('refund_time', '退款多久到账', 'knowledge', 'ragAnswer', '退款', '知识'),
('food_safety', '食品安全要注意什么', 'knowledge', 'ragAnswer', '食品安全', '知识'),
('business_hours', '营业时间', 'knowledge', 'ragAnswer', '营业', '知识'),
('handoff', '帮我退款', 'handoff', 'handoffToHuman', '人工', '售后'),
('weather', '今天天气怎么样', 'knowledge', '', '菜单', '边界'),
('hello', '你好', 'knowledge', '', '真香', '边界'),
('no_spicy', '推荐不辣的菜', 'menu', 'searchMenu', '不辣', '菜单'),
('my_orders', '我的订单', 'order', 'getLatestOrder', '订单', '订单'),
('cart_empty_q', '购物车', 'cart', 'getCart', '购物车', '购物车');
