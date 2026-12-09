# 真香外卖 · AI Native 平台

多门店外卖演示项目：一个 Spring Boot 后端，用户 H5 / 微信小程序、商家后台、平台运营台多端。

## 当前已落地

- 用户端 H5：首页、门店选择、菜单、购物车、下单、模拟支付、订单历史、再来一单、退款、评价、优惠券、AI 客服、任务管家、个人中心。
- 用户端小程序：`mp-weixin/mp-weixin`，与原课程小程序同源。
- 商家端：订单、团购核销、退款审批、菜品/套餐/分类、员工、评价管理、优惠券管理、门店账号管理、AI 知识库、AgentOps。
- 多门店：商户-门店两层，门店级菜单/订单/员工/评价/优惠券隔离；用户手动选店。
- AI：Spring AI 1.1.8 + DeepSeek 兼容接口 + Function Calling + ChatMemory + RAG（Ollama 1024 维 + Qdrant + BM25 + RRF + LLM rerank）+ SSE。
- 点评：图片评价、匿名、审核、商家回复、统计、P0 闭环。
- 优惠券：门店券模板、领取、下单校验/抵扣、取消退券、H5 选券。
- 工程：Flyway V1–V34，Qdrant 本地持久化与快照。

## 目录

```text
ai_delivery_platform/
├─ sky-take-out/                 # Spring Boot 后端（Maven 多模块）
│  ├─ sky-common/
│  ├─ sky-pojo/
│  ├─ sky-server/
│  └─ sky-ai/                    # AI 能力模块（规划/占位）
├─ web-user/                     # 用户端 H5（uni-app / HBuilderX）
├─ mp-weixin/                    # 用户端微信小程序源码
├─ fly_takeout/nginx-1.20.2/     # 商家端静态资源（html/sky）＋ nginx 配置
├─ ops-web/                      # AgentOps 前端骨架
├─ rider-app/                    # 骑手端规划目录
├─ deploy/                       # 部署脚本与说明
├─ docs/                         # 设计/报告/计划/知识库
├─ design/                       # UI 概念稿
└─ rag_kb/                       # 可导入 AI 知识库的 6 份文档
```

## 技术栈

- Java 17、Spring Boot 3.5.15、MyBatis、MySQL 8、Redis、Flyway
- Spring AI 1.1.8、DeepSeek（OpenAI 兼容）、SSE、Qdrant 1.20.2、Ollama `mxbai-embed-large`
- uni-app / Vue 2（H5、小程序）、Vue 3 构建后的商家后台静态包
- Nginx

## 本地启动（概要）

1. MySQL 8（默认 `192.168.40.133:3306/sky_take_out`，见 `application-dev.yml`）。
2. Redis `127.0.0.1:6379`。
3. 可选 Qdrant `D:\qdrant\qdrant.exe`（6333/6334）。
4. 后端：

```bash
cd sky-take-out
mvn -DskipTests package
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar
```

5. 商家端：Nginx 指向 `fly_takeout/nginx-1.20.2/html`，访问 `http://localhost/`，`admin / 123456`。
6. 用户 H5：HBuilderX 运行 `web-user` 到浏览器，默认 `http://localhost:8090`。
7. 小程序：微信开发者工具打开 `mp-weixin/mp-weixin`。

> `DEEPSEEK_API_KEY` 通过环境变量注入；未配置时 AI 走本地降级/模板，不影响订单主链路。

## 文档

- `docs/plans/多门店需求规格与开发步骤.md`
- `docs/reports/`：多门店阶段 7 验收、点评 P0、AI 能力升级、数据库结构等报告
- `docs/book/`：设计规划与知识书
- `rag_kb/`：6 份业务知识文档

## 说明

这是个人学习/演示项目，支付为模拟支付，未接真实微信支付；图片存储为本地磁盘，生产需替换 OSS；不是多租户 SaaS。
