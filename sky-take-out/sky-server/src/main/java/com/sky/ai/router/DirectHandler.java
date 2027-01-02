package com.sky.ai.router;

import com.sky.ai.LlmClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class DirectHandler implements RouteHandler {

    @Autowired(required = false)
    private LlmClient llmClient;

    @Override
    public String route() {
        return "DIRECT";
    }

    @Override
    public ChatResult handle(ChatContext context, RouteDecision decision) {
        String message = context == null || context.getMessage() == null ? "" : context.getMessage();
        String answer;
        if (isMetaQuestion(message)) {
            answer = metaAnswer(message);
        } else if (isIdentityQuestion(message)) {
            answer = identityAnswer(message);
        } else if (isLeaveRequest(message)) {
            answer = "我只负责真香外卖的点餐、订单、配送和售后，不能帮你写请假条或处理与点餐无关的事务。";
        } else if (message.contains("\u5929\u6c14")) {
            answer = "\u5929\u6c14\u67e5\u8be2\u4e0d\u5728\u771f\u9999\u5916\u5356\u7684\u670d\u52a1\u8303\u56f4\u5185\uff0c"
                    + "\u6211\u4e3b\u8981\u8d1f\u8d23\u83dc\u5355\u3001\u8ba2\u5355\u3001\u914d\u9001\u548c\u552e\u540e\u3002"
                    + "\u60f3\u5403\u70b9\u4ec0\u4e48\uff1f\u544a\u8bc9\u6211\u4eba\u6570\u548c\u9884\u7b97\uff0c\u6211\u5e2e\u4f60\u914d\u4e00\u9910\u3002";
        } else if (isSimpleArithmetic(message)) {
            answer = arithmeticAnswer(message) + "\u3002\u4e0d\u8fc7\u6211\u4e3b\u8981\u8d1f\u8d23\u70b9\u9910\u3001\u8ba2\u5355\u548c\u552e\u540e\u3002";
        } else {
            answer = answerGeneral(message);
        }
        return ChatResult.builder()
                .answer(answer)
                .sources(Collections.emptyList())
                .handler("DirectHandler")
                .route("DIRECT")
                .build();
    }


    private static final String PERSONA_PROMPT =
            "你是真香外卖的 AI 点餐管家，语气简洁、友好、口语化。被问到身份或模型时，第一句必须是「我是真香外卖的 AI 点餐管家」，不要省略品牌名。用户打招呼时先回一句「你好」再介绍自己。"
            + "自我说明：你基于 DeepSeek 大模型，连接了菜单、购物车、订单、配送和售后工具，"
            + "可以推荐菜品、配餐、查订单、查购物车、回答配送/退款/团购等规则，并引导加购或下单确认。"
            + "天气、新闻、政治、娱乐八卦等超出点餐服务范围的问题，礼貌说明不在服务范围，并把话题引导回点餐。"
            + "回答不超过 3 句话；不要使用 Markdown 标题、代码块或列表符号；不要编造价格、优惠、订单状态或配送时间；"
            + "不确定就直说不确定，不要用『换个问法试试』这类敷衍话术。";

    private static final String IDENTITY_ANSWER =
            "我是真香外卖的 AI 点餐管家"
                    + "，负责菜单、订餐、配送和售后。";
    private static final String MODEL_ANSWER =
            "我是真香外卖的 AI 点餐管家，基于 DeepSeek 大模型，"
                    + "连接菜单、购物车、订单、配送和售后工具。";

    private static final String ROLES_ANSWER =
            "不是单角色。系统按问题需要分派到 6 个专家角色：ORDER（订单/购物车）、REFUND（售后/退款）、"
                    + "MENU（菜单/配餐）、URGE（催单）、STORE（门店）、KNOWLEDGE（规则/知识）。"
                    + "简单问题只走一个路由，涉及多个领域才进入 WORKFLOW，最多并行 4 个专家，最后汇总成一条回答。";
    private static final String CHAIN_ANSWER =
            "处理链路是：用户消息 → ContextGate（判断是否继承上下文）→ AgentRouter（规则/分类器/LLM 兜底）"
                    + "→ RouteHandler（Direct/RAG/Tool/Workflow/Clarify/Handoff）→ 工具或知识检索 → AnswerVerifier "
                    + "→ ChatMemory → 记录 ai_run/ai_tool_call → 回复用户。写操作只走确认卡和确定性接口。";
    private static final String RAG_ANSWER =
            "RAG 用于退款、配送、优惠等规则和 FAQ：MySQL 知识块 + Qdrant 1024 维向量，结合 BM25、RRF 和 rerank 检索，"
                    + "回答会带引用；它只提供依据，不直接修改订单或购物车。";
    private static final String CART_ANSWER =
            "购物车由 CART ToolHandler 处理：支持查看当前门店购物车、单菜加购确认、清空；"
                    + "写入只出确认卡或确定性接口，并且按用户+门店隔离。";
    private static final String CAPABILITY_ANSWER =
            "我是真香外卖的 AI 点餐管家，可以查菜单、推荐配餐、看购物车、查订单，"
                    + "处理配送、退款、优惠规则和售后引导；价格、库存和订单状态都以工具和数据库为准。";

    private boolean isMetaQuestion(String message) {
        String t = message == null ? "" : message.toLowerCase();
        return t.contains("你是谁") || t.contains("你叫什么") || t.contains("什么模型")
                || t.contains("什么ai") || t.contains("什么助手") || t.contains("几个角色")
                || t.contains("什么角色") || t.contains("哪些角色") || t.contains("几个专家")
                || t.contains("哪些专家") || t.contains("多智能体") || t.contains("多角色")
                || t.contains("单角色") || t.contains("角色分工") || t.contains("系统链路")
                || t.contains("链路是什么") || t.contains("系统架构") || t.contains("路由怎么")
                || t.contains("工作流程") || t.contains("怎么工作") || t.contains("怎么组成")
                || t.contains("rag") || t.contains("知识库怎么") || t.contains("购物车怎么")
                || t.contains("能做什么") || t.contains("能干什么") || t.contains("能干嘛")
                || t.contains("会做什么") || t.contains("哪些能力") || t.contains("介绍一下你");
    }

    private String metaAnswer(String message) {
        String t = message == null ? "" : message.toLowerCase();
        if (t.contains("rag") || t.contains("知识库")) {
            return RAG_ANSWER;
        }
        if (t.contains("购物车")) {
            return CART_ANSWER;
        }
        if (t.contains("链路") || t.contains("架构") || t.contains("路由") || t.contains("工作流程")
                || t.contains("怎么工作") || t.contains("怎么组成")) {
            return CHAIN_ANSWER;
        }
        if (t.contains("角色") || t.contains("专家") || t.contains("多智能体")
                || t.contains("单角色") || t.contains("分工")) {
            return ROLES_ANSWER;
        }
        if (t.contains("模型") || t.contains("大模型") || t.contains("deepseek") || t.contains("什么ai")) {
            boolean realKey = llmClient != null && llmClient.isRealKeyConfigured();
            if (realKey) {
                return "我是真香外卖的 AI 点餐管家。当前已配置 DeepSeek 大模型通道用于理解与生成；"
                        + "业务价格、库存、订单和知识依据仍由工具和数据库负责。";
            }
            return "我是真香外卖的 AI 点餐管家。当前没有配置真实的大模型 Key，正在使用本地规则与模板兜底；"
                    + "配置 DEEPSEEK_API_KEY 后才会启用 DeepSeek 多专家生成。";
        }
        if (t.contains("能做什么") || t.contains("能干什么") || t.contains("能干嘛")
                || t.contains("会做什么") || t.contains("哪些能力")) {
            return CAPABILITY_ANSWER;
        }
        return "我是真香外卖的 AI 点餐管家，负责菜单、购物车、订单、配送、优惠和售后；"
                + "由 AgentRouter 按需分派到不同处理链路。";
    }

    private boolean isIdentityQuestion(String message) {
        String t = message == null ? "" : message.toLowerCase();
        return t.contains("你是谁") || t.contains("你叫什么")
                || t.contains("你是什么模型") || t.contains("你用的什么模型")
                || t.contains("你是什么ai") || t.contains("你是什么 AI")
                || t.contains("你能干什么") || t.contains("你会做什么")
                || t.contains("介绍一下你") || t.contains("你是什么助手");
    }

    private String identityAnswer(String message) {
        String t = message == null ? "" : message.toLowerCase();
        if (t.contains("模型")) return MODEL_ANSWER;
        return IDENTITY_ANSWER;
    }

    private boolean isLeaveRequest(String message) {
        return message != null && message.contains("请假条");
    }

    private String answerGeneral(String message) {
        if (llmClient != null) {
            try {
                String text = llmClient.chat(PERSONA_PROMPT, message);
                if (text != null && !text.trim().isEmpty()) {
                    return text.trim();
                }
            } catch (Exception ignored) {
                // fall through to local fallback
            }
        }
        if (message.contains("\u4f60\u597d") || message.contains("\u60a8\u597d")
                || message.toLowerCase().contains("hello") || message.toLowerCase().contains("hi")
                || message.contains("\u55e8") || message.contains("\u5728\u5417")) {
            return "\u4f60\u597d\uff0c\u6211\u662f\u771f\u9999\u5916\u5356\u7684 AI \u70b9\u9910\u7ba1\u5bb6\u3002\u53ef\u4ee5\u5e2e\u4f60\u67e5\u83dc\u5355\u3001\u770b\u8ba2\u5355\u3001\u63a8\u8350\u914d\u9910\u6216\u5904\u7406\u552e\u540e\u3002";
        }
        return "\u8fd9\u4e2a\u95ee\u9898\u6211\u6682\u65f6\u65e0\u6cd5\u786e\u8ba4\u3002\u6211\u4e3b\u8981\u8d1f\u8d23\u83dc\u5355\u3001\u8ba2\u5355\u3001\u914d\u9001\u548c\u552e\u540e\uff1b\u5982\u679c\u662f\u70b9\u9910\u95ee\u9898\uff0c\u76f4\u63a5\u544a\u8bc9\u6211\u4eba\u6570\u3001\u9884\u7b97\u6216\u83dc\u540d\u5c31\u884c\u3002";
    }

    private static final Pattern SIMPLE_ARITHMETIC =
            Pattern.compile(".*?(\\d+)\\s*([+\\-*/])\\s*(\\d+).*");

    private boolean isSimpleArithmetic(String message) {
        return message != null && SIMPLE_ARITHMETIC.matcher(message).matches();
    }

    private String arithmeticAnswer(String message) {
        Matcher matcher = SIMPLE_ARITHMETIC.matcher(message);
        if (!matcher.matches()) {
            return "\u8fd9\u4e2a\u95ee\u9898\u6211\u6682\u65f6\u65e0\u6cd5\u786e\u8ba4";
        }
        long left = Long.parseLong(matcher.group(1));
        long right = Long.parseLong(matcher.group(3));
        String op = matcher.group(2);
        long value;
        switch (op) {
            case "+":
                value = left + right;
                break;
            case "-":
                value = left - right;
                break;
            case "*":
                value = left * right;
                break;
            case "/":
                if (right == 0) {
                    return "\u9664\u6570\u4e0d\u80fd\u4e3a 0";
                }
                value = left / right;
                break;
            default:
                return "\u8fd9\u4e2a\u95ee\u9898\u6211\u6682\u65f6\u65e0\u6cd5\u786e\u8ba4";
        }
        return left + " " + op + " " + right + " = " + value;
    }
}
