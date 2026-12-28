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
        if (message.contains("\u5929\u6c14")) {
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
