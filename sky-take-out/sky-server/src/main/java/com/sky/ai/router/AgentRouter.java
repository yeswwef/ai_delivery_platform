package com.sky.ai.router;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.intent.IntentClassifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Step 2: rule -> small intent model -> LLM fallback.
 * Shadow mode only records a decision; no answer path is changed.
 *
 * Source is kept ASCII-only: Chinese literals use Java unicode escapes so the file
 * is immune to console/editor encoding changes.
 */
@Slf4j
@Component
public class AgentRouter {

    private static final Set<String> ROUTES = new HashSet<>(Arrays.asList(
            "DIRECT", "RAG", "TOOL", "WORKFLOW", "CLARIFY", "HANDOFF"
    ));

    private final IntentClassifier intentClassifier;
    private final LlmClient llmClient;
    private final AiRouterProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AgentRouter(IntentClassifier intentClassifier, LlmClient llmClient, AiRouterProperties properties) {
        this.intentClassifier = intentClassifier;
        this.llmClient = llmClient;
        this.properties = properties;
    }

    public RouteDecision decide(String message, String intentHint) {
        return attachDomains(decide(message, intentHint, null, null), message);
    }

    /**
     * 带会话上下文的决策：追问优先继承上一轮 Route，避免只看当前短句。
     */
    public RouteDecision decide(String message, String intentHint,
                                List<Map<String, String>> history, String lastIntent) {
        return attachDomains(decideInternal(message, intentHint, history, lastIntent, null, null, null, false), message);
    }

    /**
     * Step3 ContextGate：先独立分类，再判断是否继承；只有短追问或待确认动作才使用上下文。
     */
    public RouteDecision decide(String message, String intentHint,
                                List<Map<String, String>> history, String lastIntent,
                                String lastDomain, String pendingAction,
                                List<Map<String, Object>> lastProducts) {
        return attachDomains(decideInternal(message, intentHint, history, lastIntent,
                lastDomain, pendingAction, lastProducts, true), message);
    }

    private RouteDecision decideInternal(String message, String intentHint,
                                         List<Map<String, String>> history, String lastIntent,
                                         String lastDomain, String pendingAction,
                                         List<Map<String, Object>> lastProducts,
                                         boolean contextGate) {
        if (!contextGate) {
            RouteDecision multiDomain = byMultiDomainRule(message);
            if (multiDomain != null) return multiDomain;
            RouteDecision storeRule = byStoreRule(message);
            if (storeRule != null) return storeRule;
            RouteDecision followUp = byFollowUp(message, lastIntent);
            if (followUp != null) return followUp;
            RouteDecision rule = byRule(message);
            if (rule != null) return rule;
            return finishStandalone(message, intentHint);
        }

        String text = message == null ? "" : message.trim();

        // B. 短确认只消费 pendingAction，不重新猜意图。
        if (isShortConfirm(text)) {
            if (pendingAction != null && !pendingAction.trim().isEmpty()) {
                RouteDecision pending = pendingDecision(pendingAction.trim().toUpperCase());
                if (pending != null) {
                    return pending;
                }
            }
            return decision("CLARIFY", "ACTION", 0.78, "confirm without pending action");
        }

        // A. 当前问题先独立分类；明确主题/动作/对象优先于任何历史。
        RouteDecision standalone = standalone(message, intentHint);
        // byRule 的 general 兜底不是“明确主题”，省略追问要允许继承上一轮。
        if (standalone != null
                && !(isContextualFollowUp(text) && "fallback general conversation".equals(standalone.getReason()))) {
            return standalone;
        }

        // C. 只有省略式追问才继承；且必须与上一轮同 domain。
        if (isContextualFollowUp(text) && lastIntent != null && !lastIntent.isEmpty()) {
            String li = lastIntent.trim().toUpperCase();
            boolean hasLastProducts = lastProducts != null && !lastProducts.isEmpty();
            boolean sameDomain = lastDomain == null || "menu".equals(lastDomain) || "cart".equals(lastDomain)
                    || (hasLastProducts && ("MENU".equals(li) || "COMBO".equals(li) || "CART".equals(li)));
            if (sameDomain) {
                RouteDecision inherited = byFollowUp(message, lastIntent);
                if (inherited != null) {
                    return inherited;
                }
            }
        }

        // E. 上下文不足，不猜。
        return decision("CLARIFY", "UNKNOWN", 0.75, "context gate: insufficient context");
    }

    private RouteDecision standalone(String message, String intentHint) {
        RouteDecision multiDomain = byMultiDomainRule(message);
        if (multiDomain != null) return multiDomain;
        RouteDecision storeRule = byStoreRule(message);
        if (storeRule != null) return storeRule;
        RouteDecision rule = byRule(message);
        if (rule != null) return rule;
        return finishStandalone(message, intentHint);
    }

    private RouteDecision finishStandalone(String message, String intentHint) {
        String label = intentHint == null || "UNKNOWN".equals(intentHint)
                ? intentClassifier.classify(message)
                : intentHint;
        RouteDecision mapped = byIntent(label);
        if (mapped == null) {
            return byLlm(message);
        }
        if (mapped.getConfidence() >= properties.getConfidenceThreshold()) {
            return mapped;
        }
        RouteDecision llm = byLlm(message);
        return llm == null ? mapped : llm;
    }

    private boolean isShortConfirm(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.matches("^(好|好的|好呀|要|可以|行|就这样|确认|确定|加吧|都加|都加入|加入|嗯|嗯嗯|是的|对|没问题)$");
    }

    private boolean isContextualFollowUp(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.length() > 12) return false;
        return containsAny(t, "还有吗", "还有", "这个呢", "那个呢", "便宜点", "便宜一点",
                "不辣的呢", "清淡点", "换一个", "再来一个", "换一批", "再来一份");
    }

    private RouteDecision pendingDecision(String pendingAction) {
        if (pendingAction.contains("COMBO")) return decision("TOOL", "COMBO", 0.92, "pending combo confirmation");
        if (pendingAction.contains("ADD")) return decision("TOOL", "ADD_ITEM", 0.92, "pending add confirmation");
        if (pendingAction.contains("CART")) return decision("TOOL", "CART", 0.90, "pending cart confirmation");
        if (pendingAction.contains("PLACE_ORDER")) return decision("TOOL", "PLACE_ORDER", 0.90, "pending order confirmation");
        return null;
    }

    /**
     * P1：短追问继承上下文。
     * 只处理明确的同话题补充，不改变首轮/新话题的既有规则。
     */
    /**
     * 门店类问题优先于“追问继承”，避免“有别的门店推荐吗”被上一轮 MENU 吞掉。
     */
    private RouteDecision byStoreRule(String message) {
        if (message == null) {
            return null;
        }
        String text = message.trim().toLowerCase();
        // 用户纠正门店归属（“不是啊，是金山店的”）必须先于普通门店查询，
        // 否则会被 byRule 的“金山店/台江店…”直接判成 STORE_INFO。
        boolean storeCorrection = containsAny(text, "不是", "我说的是", "我说是")
                && containsAny(text, "金山", "台江", "仓山", "农大")
                && containsAny(text, "店", "的")
                && !containsAny(text, "这些菜", "这些菜品", "这单", "刚才的菜", "上面的菜");
        if (storeCorrection) {
            return decision("CLARIFY", "STORE_SWITCH", 0.92, "store correction rule");
        }
        if (containsAny(text, "别的门店", "别的店面", "其他门店", "其他店面",
                "有哪些门店", "有哪些店面", "门店列表", "门店推荐", "店面推荐",
                "推荐的店面", "推荐的门店", "哪些门店", "哪些店面", "有什么门店", "有什么店面",
                "附近门店", "附近店面", "还有什么门店", "还有什么店面", "别的店")) {
            return decision("TOOL", "STORE_LIST", 0.94, "store list rule");
        }
        if (containsAny(text, "这些菜", "这些菜品", "这些菜是")
                && containsAny(text, "哪家", "哪个", "属于", "什么店")) {
            return decision("TOOL", "STORE_ATTRIBUTION", 0.93, "store attribution rule");
        }
        if (containsAny(text, "切换", "换到", "切到", "换一家", "换门店")
                && containsAny(text, "金山", "台江", "仓山", "农大")) {
            return decision("TOOL", "STORE_SWITCH", 0.92, "store switch rule");
        }
        if (containsAny(text, "你是什么店", "你是哪家店", "你这是什么门店", "门店信息",
                "店面信息", "门店地址", "店面地址", "门店电话")
                && !containsAny(text, "菜", "菜单", "推荐")) {
            return decision("TOOL", "STORE_INFO", 0.93, "store info rule");
        }
        return null;
    }
    private RouteDecision byMultiDomainRule(String message) {
        if (message == null || message.trim().isEmpty()) return null;
        if (!properties.getMultiIntent().isEnabled() || properties.getMultiIntent().isShadow()) {
            return null;
        }
        String text = message.trim().toLowerCase();
        List<String> domains = DomainExtractor.extract(text);
        List<String> requiredRoles = DomainExtractor.requiredRoles(domains);
        if (requiredRoles.size() >= 2
                && containsAny(text, "和", "并", "再", "然后", "同时", "以及", "、", "先", "顺便", "另外")) {
            return decision("WORKFLOW", "COMPLEX", 0.90,
                    "multi-domain: " + domains + " roles=" + requiredRoles);
        }
        return null;
    }

    private RouteDecision byFollowUp(String message, String lastIntent) {
        if (message == null || lastIntent == null || lastIntent.isEmpty()
                || "UNKNOWN".equals(lastIntent)) {
            return null;
        }
        String text = message.trim();
        if (text.isEmpty()) {
            return null;
        }
        // 门店/地址/营业时间类问题不继承上一轮 MENU/COMBO。
        if (containsAny(text, "门店", "店面", "店名", "地址", "营业时间")) {
            return null;
        }
        // legacy 分支保存的 intent 是小写（menu/combo/cart），这里统一为路由常量。
        lastIntent = lastIntent.trim().toUpperCase();
        // “这些菜都是台江店的？”是问归属，不是切换门店；必须先于 storeCorrection 判断。
        if (containsAny(text, "这些菜", "这些菜品", "这单", "刚才的菜", "刚加的菜", "上面的菜")
                && containsAny(text, "哪家", "哪个", "什么店", "哪家店", "属于", "是")) {
            return decision("TOOL", "STORE_ATTRIBUTION", 0.93, "follow-up store attribution");
        }
        boolean storeCorrection = containsAny(text, "不是", "我说的是", "我说是", "是")
                && containsAny(text, "金山", "台江", "仓山", "农大")
                && containsAny(text, "店", "的");
        if (storeCorrection) {
            return decision("CLARIFY", "STORE_SWITCH", 0.90, "follow-up store correction");
        }
        if (("COMBO".equals(lastIntent) || "MENU".equals(lastIntent))
                && containsAny(text, "好", "要", "可以", "行", "就这样", "确认", "加吧", "都加", "加入")) {
            return decision("TOOL", "COMBO", 0.92, "follow-up combo confirmation");
        }
        if ("MENU".equals(lastIntent) || "COMBO".equals(lastIntent) || "CART".equals(lastIntent)) {
            if (containsAny(text, "不辣", "清淡", "便宜", "还有", "别的", "再来", "换一个",
                    "换一批", "本店", "这家", "这些", "推荐")) {
                return "COMBO".equals(lastIntent)
                        ? decision("TOOL", "COMBO", 0.86, "follow-up combo refinement")
                        : decision("TOOL", "MENU", 0.86, "follow-up menu refinement");
            }
        }
        return null;
    }

    private RouteDecision byMetaRule(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (containsAny(text, "你是谁", "你叫什么", "什么模型", "什么ai", "什么助手",
                "几个角色", "什么角色", "哪些角色", "几个专家", "哪些专家",
                "多智能体", "多角色", "单角色", "角色分工",
                "系统链路", "链路是什么", "系统架构", "路由怎么", "工作流程",
                "怎么工作", "怎么组成", "rag", "知识库怎么", "购物车怎么工作",
                "购物车是什么", "能做什么", "能干什么", "能干嘛", "会做什么",
                "哪些能力", "介绍一下你")) {
            return decision("DIRECT", "GENERAL", 0.95, "meta question");
        }
        return null;
    }

    private RouteDecision byRule(String message) {
        if (message == null || message.trim().isEmpty()) {
            return decision("CLARIFY", "UNKNOWN", 0.90, "empty input");
        }
        String text = message.trim().toLowerCase();

        // Step5：身份、专家、系统链路、RAG/购物车原理等元问题必须确定性回答，不能被知识库或业务规则抢走。
        RouteDecision meta = byMetaRule(text);
        if (meta != null) {
            return meta;
        }

        // Step4：两个及以上业务领域 + 连接词，必须进入多专家工作流，不能由单一 Handler 吞掉。
        RouteDecision multiDomain = byMultiDomainRule(text);
        if (multiDomain != null) return multiDomain;

        // 人数+预算的配餐请求优先于所有单一菜品/口味规则，避免被“不辣”“菜单”类规则抢走。
        if (text.matches(".*\\d+\\s*个?\\s*人.*(\\d+\\s*(元|块)|预算).*")) {
            return decision("TOOL", "COMBO", 0.88, "people+budget combo first");
        }
        // 只有人数 + 口味/清淡，没有预算，也属于配餐；不能落到缺槽位澄清。
        if (text.matches(".*(一|两|二|三|四|五|六|七|八|九|十|\\d+)\\s*个?\\s*人.*")
                && containsAny(text, "清淡", "不辣", "微辣", "口味", "儿童", "小孩", "老人")) {
            return decision("TOOL", "COMBO", 0.86, "people+taste combo");
        }

        // 推荐不辣的菜属于菜单检索，不能掉进旧链路/澄清。
        if (containsAny(text, "推荐") && containsAny(text, "不辣", "清淡")) {
            return decision("TOOL", "MENU", 0.88, "spicy-free menu recommendation");
        }

        // 怎么支付/如何支付属于 FAQ，不能交给“缺槽位澄清”分类器。
        if (containsAny(text, "\u600e\u4e48\u652f\u4ed8", "\u5982\u4f55\u652f\u4ed8", "\u652f\u4ed8\u65b9\u5f0f")) {
            return decision("RAG", "KNOWLEDGE", 0.90, "payment how-to");
        }

        // 下单仍走旧确定性分支：这些分支已有成熟的预览/确认卡约束，
        // 暂不纳入本轮 Router 写操作灰度，避免 Router 的通用 intent 覆盖旧业务 intent。
        if (containsAny(text, "\u4e0b\u5355") && !containsAny(text, "\u8fa3\u4e0d\u8fa3", "\u8fa3\u5417")) {
            return decision("TOOL", "PLACE_ORDER", 0.86, "place order confirmation");
        }
        if (containsAny(text, "\u600e\u4e48\u652f\u4ed8", "\u5982\u4f55\u652f\u4ed8", "\u4e0d\u8fa3")
                && !containsAny(text, "\u8fa3\u4e0d\u8fa3", "\u8fa3\u5417")) {
            return null;
        }

        // 高优先级短句：缺槽位/多域查询不能被售后或政策规则抢先
        if (containsAny(text, "\u67e5\u6700\u8fd1\u8ba2\u5355\u548c", "\u67e5\u8ba2\u5355\u548c\u8bc4\u4ef7",
                "\u67e5\u8d2d\u7269\u8f66\u548c\u83dc\u5355", "\u67e5\u8ba2\u5355\u548c\u9000\u6b3e")) {
            return decision("WORKFLOW", "COMPLEX", 0.86, "multi-domain query");
        }

        int domainCount = 0;
        if (containsAny(text, "订单")) domainCount++;
        if (containsAny(text, "购物车")) domainCount++;
        if (containsAny(text, "优惠券", "团购券", "满减")) domainCount++;
        if (containsAny(text, "菜单", "菜", "套餐", "配餐")) domainCount++;
        if (containsAny(text, "退款")) domainCount++;
        if (containsAny(text, "评价")) domainCount++;
        if (domainCount >= 2 && containsAny(text, "和", "再", "先", "然后", "并且")) {
            return decision("WORKFLOW", "COMPLEX", 0.86, "multi-domain by count");
        }
        if (containsAny(text, "我的团购券", "我的优惠券", "查我的优惠券", "查一下我的优惠券")) {
            return decision("TOOL", "COUPON", 0.88, "my coupon query");
        }

        // “哪些菜品/有什么菜”是对当前门店菜单的追问；即使上一轮在问门店信息，也应查菜单。
        if (containsAny(text, "哪些菜品", "哪些菜", "有什么菜品", "有什么菜", "菜单")
                && !containsAny(text, "门店", "店面", "店名", "地址", "营业")) {
            return decision("TOOL", "MENU", 0.90, "menu list question");
        }
        // 当前店面的菜品/口味问题：先走菜单，不要被“店面”误判为门店信息。
        if (containsAny(text, "当前店面", "当前门店", "本店", "这家店", "本门店")
                && containsAny(text, "菜", "菜品", "油炸", "炸物", "辣", "清淡", "素食", "主食", "汤", "小吃")) {
            return decision("TOOL", "MENU", 0.93, "current store menu question");
        }
        if (containsAny(text, "你这是什么店面", "你是哪家店", "当前门店", "当前店面", "本店", "这家店")) {
            return decision("TOOL", "STORE_INFO", 0.93, "current store info");
        }
        if (containsAny(text, "\u8fd9\u4e9b\u83dc", "\u8fd9\u4e9b\u83dc\u54c1", "\u8fd9\u5355", "\u521a\u624d\u7684\u83dc",
                "\u54ea\u4e2a\u5e97", "\u54ea\u5bb6\u5e97", "\u4ec0\u4e48\u5e97\u9762", "\u4ec0\u4e48\u95e8\u5e97",
                "\u5c5e\u4e8e\u54ea", "\u95e8\u5e97\u5f52\u5c5e")
                && !containsAny(text, "\u53d6\u6d88", "\u9000\u6b3e", "\u5224\u65ad", "\u5efa\u8bae")) {
            return decision("TOOL", "STORE_ATTRIBUTION", 0.93, "store attribution");
        }
        if (containsAny(text, "\u95e8\u5e97\u4fe1\u606f", "\u5e97\u94fa\u4fe1\u606f", "\u95e8\u5e97\u5730\u5740",
                "\u5e97\u94fa\u5730\u5740", "\u8054\u7cfb\u7535\u8bdd")) {
            return decision("TOOL", "STORE_INFO", 0.92, "store info");
        }

        if (containsAny(text, "\u9c7c", "\u6e05\u84b8") && !containsAny(text, "\u9000\u6b3e", "\u8ba2\u5355", "\u914d\u9001", "\u53d1\u7968")) {
            return decision("TOOL", "MENU", 0.88, "dish keyword");
        }
        if (containsAny(text, "\u4f60\u597d", "\u65e9\u4e0a\u597d", "\u665a\u4e0a\u597d", "\u8c22\u8c22", "\u518d\u89c1", "\u5728\u5417", "\u4f60\u662f\u8c01", "\u4f60\u53eb\u4ec0\u4e48", "\u4f60\u662f\u4ec0\u4e48\u6a21\u578b", "\u4f60\u662f\u4ec0\u4e48ai", "\u4f60\u662f\u4ec0\u4e48AI", "\u4ec0\u4e48ai", "\u771f\u9999\u5916\u5356\u662f\u4ec0\u4e48", "\u4f60\u80fd\u5e72\u561b", "\u4f60\u4f1a\u505a\u4ec0\u4e48", "\u8bb2\u4e2a\u7b11\u8bdd", "\u5929\u6c14", "\u73b0\u5728\u51e0\u70b9")) {
            return decision("DIRECT", "GENERAL", 0.90, "smalltalk/identity keyword");
        }

        // “昨天那单花了多少钱”是查订单金额，不能被“多少钱”误判成菜品价格
        if (containsAny(text, "那单", "这单", "上一单", "昨天那", "上一顿", "刚刚那")
                && !containsAny(text, "推荐", "菜", "菜单", "套餐")) {
            return decision("TOOL", "ORDER", 0.90, "order amount question");
        }
        // “最近订单是什么状态/订单状态”是查订单，不是政策问答。
        if (containsAny(text, "\u6700\u8fd1\u8ba2\u5355", "\u8ba2\u5355\u72b6\u6001")
                && !containsAny(text, "\u518d", "\u5e76", "\u7136\u540e", "\u5224\u65ad", "\u6bd4\u8f83", "\u5efa\u8bae")) {
            return decision("TOOL", "ORDER", 0.90, "order status keyword");
        }

        boolean policyAsk = containsAny(text, "\u600e\u4e48\u5904\u7406", "\u600e\u4e48\u529e", "\u600e\u4e48\u8d54", "\u7535\u8bdd", "\u653f\u7b56", "\u89c4\u5b9a", "\u6d41\u7a0b", "\u600e\u4e48\u7533\u8bf7", "\u5982\u4f55\u5904\u7406", "\u600e\u4e48\u89e3\u51b3", "\u80fd\u9000\u5417", "\u53ef\u4ee5\u9000\u5417");
        boolean safety = containsAny(text, "\u98df\u54c1\u5b89\u5168", "\u5f02\u7269", "\u5403\u574f", "\u62c9\u809a\u5b50", "\u53d8\u8d28", "\u5c11\u9001", "\u6f0f\u9001", "\u6492\u6f0f", "\u6295\u8bc9", "\u9000\u6b3e");
        // “吃到异物怎么办/食品安全电话”是政策咨询，不是直接投诉动作
        if (safety && containsAny(text, "\u600e\u4e48\u529e", "\u600e\u4e48\u5904\u7406", "\u7535\u8bdd", "\u89c4\u5219", "\u6d41\u7a0b")) {
            return decision("RAG", "FAQ", 0.88, "safety policy question");
        }
        if (containsAny(text, "\u5403\u574f", "\u62c9\u809a\u5b50", "\u5f02\u7269", "\u8d28\u53d8", "\u6295\u8bc9", "\u9a9a\u6270", "\u5a01\u80c1")) {
            return decision("HANDOFF", "AFTER_SALE", 0.92, "food safety/complaint");
        }
        if (policyAsk && safety) {
            return decision("RAG", "FAQ", 0.88, "safety policy question");
        }
        if (containsAny(text, "\u9000\u6b3e\u4e00\u76f4\u4e0d\u5230\u8d26", "\u4e00\u76f4\u4e0d\u5230\u8d26", "\u9000\u6b3e\u88ab\u62d2", "\u62d2\u7edd\u9000\u6b3e")) {
            return decision("HANDOFF", "AFTER_SALE", 0.92, "refund dispute");
        }

        if ("\u591a\u4e45\u5230".equals(text) || "\u5e2e\u6211\u5904\u7406".equals(text)
                || "\u770b\u770b\u8fd9\u4e2a".equals(text) || "\u5e2e\u6211\u770b\u770b".equals(text)
                || "\u6765\u4e00\u4efd".equals(text)) {
            return decision("CLARIFY", "CLARIFY", 0.84, "short request missing slot");
        }
        if (containsAny(text, "\u8d2d\u7269\u8f66")) {
            return decision("TOOL", "CART", 0.90, "cart keyword");
        }
        if (text.contains("\u5238") && (text.contains("\u8fc7\u671f") || text.contains("\u9000\u6b3e") || text.contains("\u9000"))) {
            return decision("RAG", "FAQ", 0.90, "coupon refund/expired");
        }
        if (containsAny(text, "\u56e2\u8d2d\u5238", "\u4f18\u60e0\u5238")) {
            return decision("RAG", "KNOWLEDGE", 0.85, "coupon policy");
        }
        if (containsAny(text, "\u67e5\u6700\u8fd1\u8ba2\u5355\u548c", "\u67e5\u6211\u7684\u8ba2\u5355\u548c",
                "\u67e5\u8ba2\u5355\u548c\u8bc4\u4ef7", "\u67e5\u8d2d\u7269\u8f66\u548c\u83dc\u5355",
                "\u67e5\u8ba2\u5355\u548c\u9000\u6b3e")) {
            return decision("WORKFLOW", "COMPLEX", 0.86, "multi-domain query");
        }

        // 配送费/起送/营业时间等是门店事实，不能被“如果/多少钱”误判为复杂任务。
        if (containsAny(text, "\u54ea\u4e9b\u5e97\u9762", "\u54ea\u4e9b\u95e8\u5e97", "\u54ea\u51e0\u5bb6\u5e97", "\u54ea\u4e9b\u5e97")
                && containsAny(text, "\u914d\u9001", "\u9001")) {
            return decision("RAG", "STORE_DELIVERY", 0.92, "stores that can deliver");
        }
        if (containsAny(text, "\u914d\u9001\u8d39", "\u914d\u9001\u5f97\u591a\u5c11\u94b1", "\u914d\u9001\u591a\u5c11\u94b1", "\u8fd0\u8d39", "\u8d77\u9001", "\u914d\u9001\u8303\u56f4", "\u914d\u9001\u65f6\u95f4", "\u591a\u4e45\u9001\u5230")
                || (containsAny(text, "\u914d\u9001", "\u8d77\u9001", "\u8fd0\u8d39") && containsAny(text, "\u591a\u5c11", "\u51e0\u5757", "\u8d39\u7528", "\u94b1"))) {
            return decision("RAG", "FAQ", 0.90, "store delivery fact");
        }

        // 先识别多步业务，再判断“缺槽位”，否则“查订单，再推荐加菜”会被误判 Clarify
        boolean complex = containsAny(text, "\u5e76", "\u518d", "\u7136\u540e", "\u5224\u65ad", "\u6bd4\u8f83", "\u7b97\u4e00\u4e0b", "\u5148", "\u82e5", "\u5219", "\u5982\u679c", "\u5bf9\u6bd4", "\u5206\u522b", "\u4e24\u4e2a\u65b9\u6848", "\u8de8\u5e97", "\u91cd\u590d\u4e0b\u5355", "\u5efa\u8bae");
        boolean business = containsAny(text, "\u8ba2\u5355", "\u9000\u6b3e", "\u8d2d\u7269\u8f66", "\u83dc\u5355", "\u4f18\u60e0\u5238", "\u56e2\u8d2d\u5238", "\u95e8\u5e97", "\u914d\u9001", "\u5730\u5740", "\u5957\u9910", "\u8bc4\u4ef7");
        if (complex && business) {
            return decision("WORKFLOW", "COMPLEX", 0.86, "multi-step keyword");
        }

        // 单菜/主食的“来一份、加一份”属于菜单检索，不是购物车列表
        if (containsAny(text, "来一份", "点一份", "加一份", "加两个菜", "加两份")) {
            return decision("TOOL", "CART", 0.88, "single dish add keyword");
        }

        if (isClarify(text)) {
            return decision("CLARIFY", "CLARIFY", 0.86, "missing slot");
        }

        if (containsAny(text, "\u6295\u8bc9", "\u5f02\u7269", "\u62c9\u809a\u5b50", "\u53d8\u8d28", "\u6001\u5ea6\u5f88\u5dee", "\u9a82\u4eba", "\u4eba\u5de5", "\u9a9a\u6270", "\u5934\u53d1", "\u4e2d\u6bd2", "\u4e0d\u9000\u6b3e", "\u5077\u5403", "\u6492\u4e86", "\u5c11\u9001", "\u6f0f\u9001", "\u63d0\u524d\u70b9\u9001\u8fbe", "\u865a\u5047\u5ba3\u4f20", "\u4e0d\u8ba9\u7528", "\u91d1\u989d\u4e0d\u5bf9", "\u98df\u54c1\u5b89\u5168", "\u866b\u5b50", "\u62d2\u7edd\u5f00\u53d1\u7968", "\u5a01\u80c1", "\u62a5\u8b66", "\u66dd\u5149", "\u5f02\u5473", "\u8fc7\u654f", "\u8d1f\u8d23\u4eba", "\u62d2\u7edd\u5904\u7406\u552e\u540e")) {
            return decision("HANDOFF", "AFTER_SALE", 0.92, "high risk keyword");
        }

        if (text.contains("退款") && !containsAny(text, "多久", "时效", "到账", "规则", "怎么退", "能退吗", "可以退吗", "原路", "返回", "返")) {
            return decision("HANDOFF", "AFTER_SALE", 0.90, "refund request");
        }

        // 配送范围问题（能送到金山吗）走配送规则，不能当成门店信息查询
        if (!containsAny(text, "多久", "多长时间", "几点", "何时")
                && containsAny(text, "送到", "能送", "送得到", "配送范围", "送不送")) {
            return decision("RAG", "STORE_DELIVERY", 0.90, "delivery range");
        }

        // store / my coupon before policy
        if (containsAny(text, "\u91d1\u5c71\u5e97", "\u53f0\u6c5f\u5e97", "\u4ed3\u5c71", "\u519c\u5927\u5e97", "\u6211\u7684\u4f18\u60e0\u5238")) {
            // “台江店有什么菜/台江店有油炸的吗”是门店限定下的菜单问题，不能当成门店信息查询。
            if (containsAny(text, "\u83dc", "\u83dc\u5355", "\u63a8\u8350", "\u5403\u4ec0\u4e48", "\u8fa3",
                    "\u6cb9\u70b8", "\u6e05\u6de1", "\u597d\u5403", "\u62db\u724c", "\u5206\u91cf", "\u4fbf\u5b9c", "\u6027\u4ef7\u6bd4")) {
                return decision("TOOL", "MENU", 0.90, "store + menu keyword");
            }
            return decision("TOOL", "STORE", 0.90, "store keyword before policy");
        }

        // 价格排序问题（最贵/最便宜 N 道菜）走菜单检索，别落到通用对话让模型编价格
        if (containsAny(text, "\u6700\u8d35", "\u6700\u4fbf\u5b9c", "\u4ef7\u683c\u6700\u9ad8", "\u4ef7\u683c\u6700\u4f4e")
                && containsAny(text, "\u83dc", "\u83dc\u54c1", "\u51e0\u9053", "\u51e0\u4e2a", "top", "TOP")) {
            return decision("TOOL", "MENU", 0.92, "dish price ranking");
        }
        // 菜品属性/价格问题：即使没带门店前缀，也应该查菜单工具，而不是落到通用对话让模型猜
        if (containsAny(text, "\u6cb9\u70b8", "\u4e0d\u8fa3", "\u5fae\u8fa3", "\u4e2d\u8fa3", "\u7279\u8fa3", "\u6e05\u6de1", "\u8fa3\u7684", "\u8fa3", "\u9178\u751c", "\u9178", "\u751c", "\u82e6", "\u82e6\u5473", "\u5e26\u70b9\u8fa3", "\u53e3\u5473")
                && containsAny(text, "\u83dc", "\u83dc\u54c1", "\u9053", "\u6709\u6ca1\u6709", "\u54ea\u4e9b", "\u5417", "\u7b97\u4e0d\u7b97", "\u662f\u4e0d\u662f", "\u5e26\u70b9", "\u53e3\u5473",
                    "\u8fa3\u4e0d\u8fa3", "\u751c\u4e0d\u751c", "\u9178\u4e0d\u9178", "\u82e6\u4e0d\u82e6", "\u6e05\u6de1\u4e0d\u6e05\u6de1")) {
            return decision("TOOL", "MENU", 0.90, "dish attribute question");
        }
        if (containsAny(text, "\u591a\u5c11\u94b1", "\u4ef7\u683c", "\u51e0\u5757", "\u8d35\u4e0d\u8d35")
                && !containsAny(text, "\u8d77\u9001", "\u914d\u9001", "\u4eba\u5747", "\u5957\u9910")) {
            return decision("TOOL", "MENU", 0.86, "dish price question");
        }

        if (text.matches(".*\\d+\\s*个?\\s*人.*(\\d+\\s*(元|块)|预算).*")) {
            return decision("TOOL", "COMBO", 0.88, "people+budget combo early");
        }

        // 发票怎么开/怎么开发票属于常见 FAQ，显式走知识库，不能被售后/转人工规则抢走。
        // 放在高危售后规则之后，保证“拒绝开发票”等投诉场景仍走转人工。
        if (containsAny(text, "\u53d1\u7968", "\u5f00\u7968")
                && !containsAny(text, "\u62d2\u7edd\u5f00\u53d1\u7968", "\u62d2\u7edd\u5f00\u7968", "\u4e0d\u7ed9\u53d1\u7968", "\u4e0d\u7ed9\u5f00\u7968")) {
            return decision("RAG", "FAQ", 0.94, "invoice faq");
        }

        if (containsAny(text, "\u914d\u9001\u8d39", "\u914d\u9001\u8303\u56f4", "\u591a\u4e45", "\u591a\u957f\u65f6\u95f4", "\u9000\u6b3e", "\u53d1\u7968", "\u8425\u4e1a", "\u4f18\u60e0\u5238", "\u98df\u54c1\u5b89\u5168", "\u4f1a\u5458", "\u652f\u4ed8\u65b9\u5f0f", "\u81ea\u53d6", "\u8d77\u9001", "\u6253\u5305", "\u53e0\u52a0", "\u5dee\u8bc4", "\u533f\u540d", "\u8bc4\u4ef7", "\u8d85\u65f6\u600e\u4e48\u8d54", "\u5c11\u9001\u6f0f\u9001\u600e\u4e48", "\u600e\u4e48\u6838\u9500", "\u6ca1\u7528\u80fd\u9000", "\u53ef\u4ee5\u6253\u5305", "\u9ad8\u5cf0", "\u6df1\u591c", "\u4e0b\u5355\u65f6\u95f4", "\u5ef6\u8fdf", "\u662f\u4ec0\u4e48", "\u4e3a\u4ec0\u4e48", "\u600e\u4e48\u505a", "\u914d\u65b9", "\u5b9a\u4e49")) {
            return decision("RAG", "FAQ", 0.86, "policy/knowledge keyword");
        }

        if (containsAny(text, "\u8d2d\u7269\u8f66")) {
            return decision("TOOL", "CART", 0.90, "cart keyword");
        }
        if (containsAny(text, "\u56e2\u8d2d\u5238", "\u4f18\u60e0\u5238")) {
            return decision("RAG", "KNOWLEDGE", 0.85, "coupon policy");
        }
        if (containsAny(text, "\u91d1\u5c71\u5e97", "\u53f0\u6c5f\u5e97", "\u4ed3\u5c71", "\u519c\u5927\u5e97", "\u6211\u7684\u8ba2\u5355", "\u8ba2\u5355\u5217\u8868", "\u8ba2\u5355\u5230\u54ea", "\u521a\u624d\u90a3\u5355", "\u8fd9\u5355", "\u90a3\u5355", "\u8ba2\u5355", "\u8d2d\u7269\u8f66", "\u83dc\u5355", "\u5957\u9910", "\u56e2\u8d2d\u5238", "\u6211\u7684\u4f18\u60e0\u5238")) {
            return decision("TOOL", "ORDER", 0.88, "order/menu keyword");
        }
        if (containsAny(text, "推荐3人", "推荐2人", "推荐4人", "2人150", "3人100", "4人200", "3人100元")) {
            return decision("TOOL", "COMBO", 0.88, "combo recommendation");
        }

        if (text.matches(".*\\d+\\s*人.*\\d+\\s*(元|块).*")) {
            return decision("TOOL", "COMBO", 0.86, "people+budget combo");
        }
        if (containsAny(text, "加两份", "删掉", "删除一道")) {
            return decision("TOOL", "CART", 0.86, "cart mutation keyword");
        }
        if (containsAny(text, "\u63a8\u8350", "\u62db\u724c\u83dc", "\u62db\u724c")) {
            return decision("TOOL", "MENU", 0.84, "menu recommendation");
        }
        if (containsAny(text, "\u5224\u65ad", "\u5efa\u8bae", "\u5e2e\u6211\u770b") && business) {
            return decision("WORKFLOW", "COMPLEX", 0.84, "multi-step fallback");
        }
        // 没有命中任何业务、售后、工具规则的，按普通对话处理，避免 Router 返回 null 后落回旧链路
        if (!business && !containsAny(text, "\u8ba2\u5355", "\u9000\u6b3e", "\u83dc", "\u5e97", "\u5238", "\u914d\u9001",
                "\u5730\u5740", "\u6295\u8bc9", "\u552e\u540e", "\u8d2d\u7269\u8f66")) {
            return decision("DIRECT", "GENERAL", 0.78, "fallback general conversation");
        }
        return null;
    }

    private boolean isClarify(String text) {
        String[] exact = {"\u5e2e\u6211\u53d6\u6d88", "\u67e5\u4e00\u4e0b\u8ba2\u5355", "\u9000\u4e86\u5427", "\u53d6\u6d88\u5427", "\u6539\u4e00\u4e0b", "\u90a3\u4e2a\u8ba2\u5355\u600e\u4e48\u6837\u4e86", "\u518d\u4e0b\u4e00\u5355", "\u6709\u4f18\u60e0\u5417", "\u80fd\u4fbf\u5b9c\u70b9\u5417", "\u9001\u4e0d\u9001", "\u9000\u6211\u94b1", "\u8fd9\u4e2a\u80fd\u9000\u5417", "\u6362\u4e00\u5bb6", "\u6211\u8981\u70b9\u9910", "\u968f\u4fbf", "\u770b\u7740\u529e", "\u8001\u6837\u5b50", "\u521a\u624d\u90a3\u4e2a", "\u518d\u4e70\u4e00\u6b21", "\u5e2e\u6211\u6539\u4e00\u4e0b"};
        for (String s : exact) {
            if (text.contains(s)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private RouteDecision byIntent(String label) {
        switch (label) {
            case "IDENTITY":
            case "GREETING":
            case "META":
            case "FOLLOW_UP":
                return decision("DIRECT", label, 0.86, "intent " + label);
            case "FAQ":
                return decision("RAG", label, 0.84, "intent FAQ");
            case "CLARIFY":
                return decision("CLARIFY", label, 0.82, "intent CLARIFY");
            case "AFTER_SALE":
                return decision("HANDOFF", label, 0.86, "intent AFTER_SALE");
            case "COMPLEX":
                return decision("WORKFLOW", label, 0.80, "intent COMPLEX");
            case "ORDER_STATUS":
            case "ORDER_DETAIL":
            case "CART":
            case "ADD_ITEM":
            case "PLACE_ORDER":
            case "COMBO":
            case "MENU":
            case "STORE":
            case "STORE_INFO":
            case "STORE_ATTRIBUTION":
                return decision("TOOL", label, 0.82, "intent " + label);
            case "GENERAL":
                return null;
            default:
                return null;
        }
    }

    /** LLM fallback is allowed only when Router is enabled; shadow mode stays zero-cost. */
    private RouteDecision byLlm(String message) {
        if (!properties.isEnabled() || !properties.isLlmFallback() || !llmClient.enabled()) {
            return null;
        }
        try {
            String prompt = "You are a router for a food delivery AI. Output ONLY JSON, no markdown. "
                    + "route must be one of DIRECT, RAG, TOOL, WORKFLOW, CLARIFY, HANDOFF. "
                    + "DIRECT=greeting/identity/meta; RAG=FAQ/policy/knowledge; TOOL=single real-time tool; "
                    + "WORKFLOW=multi-step cross-domain; CLARIFY=missing key slot; HANDOFF=complaint/food safety/complex after-sale. "
                    + "Schema: {\"route\":\"TOOL\",\"intent\":\"ORDER_STATUS\",\"confidence\":0.8,\"reason\":\"...\"}";
            String raw = llmClient.chat(prompt, message);
            if (raw == null) {
                return null;
            }
            String json = extractJson(raw);
            JsonNode node = objectMapper.readTree(json);
            String route = node.path("route").asText("").toUpperCase();
            if (!ROUTES.contains(route)) {
                return null;
            }
            return decision(route,
                    node.path("intent").asText("UNKNOWN"),
                    node.path("confidence").asDouble(0.7),
                    "llm: " + node.path("reason").asText(""));
        } catch (Exception e) {
            log.warn("router llm fallback failed: {}", e.getMessage());
            return null;
        }
    }

    private String extractJson(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        return start >= 0 && end > start ? raw.substring(start, end + 1) : raw;
    }

    private RouteDecision attachDomains(RouteDecision decision, String message) {
        if (decision == null) return null;
        List<String> ruleDomains = DomainExtractor.extract(message);
        List<String> domains = new ArrayList<>(ruleDomains);
        String source = "rule";
        AiRouterProperties.LlmMultiLabel labelCfg = properties.getLlmMultiLabel();
        if (labelCfg != null && labelCfg.isEnabled() && llmClient != null && llmClient.isRealKeyConfigured()) {
            List<String> llmDomains = llmDomains(message);
            if (llmDomains != null && !llmDomains.isEmpty()) {
                if (labelCfg.isShadow()) {
                    decision.setShadowDomains(llmDomains);
                    decision.setShadowRoute(ruleDomains.size() >= 2 ? "WORKFLOW" : null);
                    decision.setShadowDiff("llm-domains=" + llmDomains);
                    source = "shadow-llm";
                } else {
                    for (String domain : llmDomains) {
                        if (!domains.contains(domain)) domains.add(domain);
                    }
                    source = "rule+llm";
                }
            }
        }
        decision.setDomains(domains);
        decision.setDomainSource(source);

        AiRouterProperties.MultiIntent multiCfg = properties.getMultiIntent();
        if (multiCfg != null && multiCfg.isShadow() && decision.getShadowRoute() == null) {
            List<String> roles = DomainExtractor.requiredRoles(ruleDomains);
            if (roles.size() >= 2 && isMultiDomainTurn(message)) {
                decision.setShadowRoute("WORKFLOW");
                decision.setShadowDomains(ruleDomains);
                decision.setShadowDiff("domains=" + ruleDomains + " roles=" + roles);
                decision.setDomainSource("shadow-rule");
            }
        }
        return decision;
    }

    private boolean isMultiDomainTurn(String message) {
        if (message == null) return false;
        return containsAny(message.trim().toLowerCase(), "和", "并", "再", "然后", "同时", "以及", "、", "先", "顺便", "另外");
    }

    private List<String> llmDomains(String message) {
        try {
            String prompt = "Classify the business domains of this food-delivery question. "
                    + "Allowed values: ORDER, CART, MENU, STORE, COUPON, POLICY, AFTER_SALE. "
                    + "Output ONLY a JSON array, e.g. [\"ORDER\",\"MENU\"]. "
                    + "If uncertain output [].";
            String raw = llmClient.chat(prompt, message);
            if (raw == null) return null;
            int start = raw.indexOf('[');
            int end = raw.lastIndexOf(']');
            if (start < 0 || end <= start) return null;
            JsonNode node = objectMapper.readTree(raw.substring(start, end + 1));
            List<String> out = new ArrayList<>();
            if (node.isArray()) {
                for (JsonNode item : node) {
                    String d = item.asText("").toUpperCase();
                    if (java.util.Arrays.asList("ORDER", "CART", "MENU", "STORE", "COUPON", "POLICY", "AFTER_SALE").contains(d)) {
                        out.add(d);
                    }
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("llm domain labelling failed: {}", e.getMessage());
            return null;
        }
    }

    private RouteDecision decision(String route, String intent, double confidence, String reason) {
        if (confidence < 0) confidence = 0;
        if (confidence > 1) confidence = 1;
        return RouteDecision.builder()
                .route(route)
                .intent(intent)
                .confidence(confidence)
                .reason(reason)
                .build();
    }
}
