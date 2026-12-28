package com.sky.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.util.AnswerSanitizer;
import com.sky.context.BaseContext;
import com.sky.mapper.CopilotChatMapper;
import com.sky.service.MerchantCopilotChatService;
import com.sky.service.MerchantCopilotService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 商家 AI 参谋对话：每轮把确定性数据快照 + 历史对话 + 商户约束交给模型；
 * 所有数字来自 SQL，模型只负责解释与建议，不写业务表。
 */
@Service
@Slf4j
public class MerchantCopilotChatServiceImpl implements MerchantCopilotChatService {

    private static final int MAX_HISTORY = 8;
    private static final int MAX_MESSAGE_LEN = 1000;
    private static final String[] DATA_FIELDS = {
            "orders", "topDishes", "dishes", "dishCounts", "setmealCounts",
            "reviews", "badTags", "recentBad", "campaign", "lowMargin", "lowMarginNote"
    };
    private static final Pattern BUDGET_PATTERN =
            Pattern.compile("(?:预算|投入|费用)[^\\d]{0,8}(\\d+)\\s*(?:元|块)?");
    private static final Pattern BUDGET_PATTERN2 =
            Pattern.compile("(?:最多|不超过|控制在|只有)\\s*(\\d+)\\s*(?:元|块)");

    private static final String CHAT_SYSTEM_PROMPT =
            "你是餐饮门店经营分析助手「商家 AI 参谋」，正在和店主/店长进行多轮对话。必须遵守：\n" +
            "1. 只能依据下方 FACTS（确定性 SQL 统计结果）中的事实数据回答，严禁编造 FACTS 中不存在的数字、菜品、评价或活动；" +
            "引用数字必须与 FACTS 一致；若用户给出假设条件（如预算、折扣），可以做算术推演，但要明确标注“按此假设估算”。\n" +
            "2. 必须遵守 CONSTRAINTS 中用户声明过的约束，不得建议与约束冲突的做法；若约束导致无法给建议，如实说明。\n" +
            "3. 你只提供经营建议，不能直接修改菜单、订单或优惠券；需要执行写操作时提醒用户去对应后台页面手工操作或走审批。\n" +
            "4. 用简体中文、口语化、简洁回答，最多 4 条建议；不要 Markdown 标题、不要表格、不要代码块。\n" +
            "5. FACTS 缺少回答所需信息时，明确说明缺少什么并建议补充什么数据，不要猜测。\n" +
            "6. 用户问“为什么”时，先引用 FACTS 中的相关数字再解释。\n" +
            "7. 如果用户不认同之前的建议，接受并基于同一份数据重新给出替代方案，不要重复原话。";

    @Autowired
    private CopilotChatMapper chatMapper;
    @Autowired
    private MerchantCopilotService copilotService;
    @Autowired
    private LlmClient llmClient;
    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public Map<String, Object> chat(Long employeeId, Long conversationId, String message, Integer days) {
        if (employeeId == null) {
            throw new IllegalArgumentException("未登录");
        }
        String msg = message == null ? "" : message.trim();
        if (msg.isEmpty()) {
            throw new IllegalArgumentException("请输入想咨询的内容");
        }
        if (msg.length() > MAX_MESSAGE_LEN) {
            throw new IllegalArgumentException("消息过长，请控制在 " + MAX_MESSAGE_LEN + " 字以内");
        }

        Map<String, Object> conv = null;
        if (conversationId != null) {
            conv = chatMapper.getConversation(conversationId, employeeId);
            if (conv == null) {
                throw new IllegalArgumentException("会话不存在或无权访问");
            }
        }
        int d = days != null && days > 0
                ? Math.min(days, 90)
                : (conv != null ? ((Number) conv.get("days")).intValue() : 7);
        List<String> constraints = mergeConstraints(msg, parseConstraints(
                conv == null ? null : (String) conv.get("constraintsJson")));
        String constraintsJson = toJson(constraints);

        List<Map<String, Object>> history = new ArrayList<>();
        Long convId;
        if (conv == null) {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("employeeId", employeeId);
            params.put("storeId", BaseContext.getStoreId());
            params.put("days", d);
            params.put("title", msg.length() > 30 ? msg.substring(0, 30) : msg);
            params.put("constraintsJson", constraintsJson);
            chatMapper.insertConversation(params);
            convId = ((Number) params.get("id")).longValue();
        } else {
            convId = conversationId;
            List<Map<String, Object>> recent = chatMapper.recentMessages(convId, MAX_HISTORY);
            if (recent != null) {
                Collections.reverse(recent);
                history.addAll(recent);
            }
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("id", convId);
            params.put("employeeId", employeeId);
            params.put("days", d);
            params.put("constraintsJson", constraintsJson);
            params.put("title", null);
            chatMapper.updateConversation(params);
        }

        insertMessage(convId, "user", msg, null);

        Map<String, Object> snapshot = copilotService.snapshot(d);
        String factsJson = toJson(snapshot);
        String systemPrompt = CHAT_SYSTEM_PROMPT
                + "\nCONSTRAINTS=" + constraintsJson
                + "\nFACTS=" + factsJson;
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(message("system", systemPrompt));
        for (Map<String, Object> h : history) {
            String role = String.valueOf(h.get("role"));
            String content = h.get("content") == null ? "" : String.valueOf(h.get("content"));
            if (("user".equals(role) || "assistant".equals(role)) && !content.trim().isEmpty()) {
                messages.add(message(role, truncate(content, 800)));
            }
        }
        messages.add(message("user", msg));

        long start = System.currentTimeMillis();
        String raw = null;
        boolean llmUsed = false;
        String error = null;
        if (llmClient.enabled()) {
            try {
                raw = llmClient.chatMessages(messages);
            } catch (Exception e) {
                error = "LLM 调用异常: " + e.getMessage();
                log.warn("商户 Copilot 对话 LLM 调用异常: {}", e.getMessage());
            }
        } else {
            error = "LLM 未配置";
        }
        String answer;
        if (raw != null && !raw.trim().isEmpty()) {
            answer = AnswerSanitizer.sanitize(raw);
            llmUsed = true;
        } else {
            answer = fallback(snapshot, constraints, d);
            if (error == null) {
                error = "LLM 未返回，使用模板摘要";
            }
        }
        if (answer == null || answer.trim().isEmpty()) {
            answer = fallback(snapshot, constraints, d);
        }
        int latency = (int) (System.currentTimeMillis() - start);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("llmUsed", llmUsed);
        meta.put("constraints", constraints);
        meta.put("dataFields", Arrays.asList(DATA_FIELDS));
        meta.put("latencyMs", latency);
        insertMessage(convId, "assistant", answer, toJson(meta));

        Map<String, Object> run = new LinkedHashMap<>();
        run.put("conversationId", convId);
        run.put("employeeId", employeeId);
        run.put("storeId", snapshot.get("storeId"));
        run.put("days", d);
        run.put("question", msg.length() > 990 ? msg.substring(0, 990) : msg);
        run.put("dataFields", String.join(",", DATA_FIELDS));
        run.put("llmUsed", llmUsed ? 1 : 0);
        run.put("latencyMs", latency);
        run.put("errorMsg", error == null ? null : truncate(error, 480));
        try {
            chatMapper.insertRun(run);
        } catch (Exception e) {
            log.warn("记录 copilot_run 失败: {}", e.getMessage());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("conversationId", convId);
        out.put("answer", answer);
        out.put("llmUsed", llmUsed);
        out.put("days", d);
        out.put("storeScope", snapshot.get("storeScope"));
        out.put("storeId", snapshot.get("storeId"));
        out.put("constraints", constraints);
        out.put("dataFields", Arrays.asList(DATA_FIELDS));
        out.put("latencyMs", latency);
        return out;
    }

    @Override
    public List<Map<String, Object>> conversations(Long employeeId) {
        if (employeeId == null) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> rows = chatMapper.listConversations(employeeId);
        return rows == null ? new ArrayList<>() : rows;
    }

    @Override
    public List<Map<String, Object>> messages(Long employeeId, Long conversationId) {
        if (employeeId == null || conversationId == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        Map<String, Object> conv = chatMapper.getConversation(conversationId, employeeId);
        if (conv == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        List<Map<String, Object>> rows = chatMapper.listMessages(conversationId, 200);
        return rows == null ? new ArrayList<>() : rows;
    }

    private void insertMessage(Long conversationId, String role, String content, String metaJson) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("conversationId", conversationId);
        msg.put("role", role);
        msg.put("content", content);
        msg.put("metaJson", metaJson);
        chatMapper.insertMessage(msg);
    }

    private Map<String, String> message(String role, String content) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("role", role);
        m.put("content", content);
        return m;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<String> parseConstraints(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            List<String> list = objectMapper.readValue(json, new TypeReference<List<String>>() {});
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * 从商户消息中确定性提取/更新长期约束（不经过模型），支持“重置约束/可以降价了”等解除说法。
     */
    private List<String> mergeConstraints(String msg, List<String> current) {
        List<String> list = new ArrayList<>(current == null ? new ArrayList<>() : current);
        String m = msg == null ? "" : msg;
        if (containsAny(m, "重置约束", "清空约束", "重新开始", "忽略之前的约束", "忽略之前约束")) {
            list.clear();
        }
        if (containsAny(m, "可以降价", "接受降价", "降价没问题", "不介意降价", "能降价")) {
            list.remove("不降价");
        }
        if (containsAny(m, "预算不限", "预算充足", "预算没问题", "不考虑预算")) {
            list.removeIf(x -> x.startsWith("预算"));
        }
        if (containsAny(m, "可以做活动", "愿意做活动", "接受活动", "可以搞活动")) {
            list.remove("不做活动");
        }
        if (containsAny(m, "可以清库存", "不用清库存", "不急着清库存")) {
            list.remove("清库存");
        }
        if (containsAny(m, "可以做满减", "愿意做满减", "接受满减")) {
            list.remove("不做满减");
        }
        if (containsAny(m, "不降价", "别降价", "不能降价", "不打折", "不做打折", "不要降价", "不想降价")) {
            addConstraint(list, "不降价");
        }
        Matcher bm = BUDGET_PATTERN.matcher(m);
        if (bm.find()) {
            addConstraint(list, "预算¥" + bm.group(1));
        } else {
            Matcher bm2 = BUDGET_PATTERN2.matcher(m);
            if (bm2.find()) {
                addConstraint(list, "预算¥" + bm2.group(1));
            }
        }
        if (containsAny(m, "清库存", "清理库存", "清掉库存")) {
            addConstraint(list, "清库存");
        }
        if (containsAny(m, "不做活动", "不想做活动", "不搞活动", "不参加活动", "不上活动")) {
            addConstraint(list, "不做活动");
        }
        if (containsAny(m, "不做满减", "不要满减", "不上满减", "不想做满减")) {
            addConstraint(list, "不做满减");
        }
        if (containsAny(m, "不涨价", "不能涨价", "别涨价", "不调价")) {
            addConstraint(list, "不涨价");
        }
        if (containsAny(m, "不投广告", "不做推广", "不投广告费")) {
            addConstraint(list, "不做推广");
        }
        if (containsAny(m, "只做堂食", "不做外卖")) {
            addConstraint(list, "只做堂食");
        }
        List<String> out = new ArrayList<>();
        for (String c : list) {
            if (c != null && !c.trim().isEmpty() && !out.contains(c.trim())) {
                out.add(c.trim());
            }
            if (out.size() >= 10) {
                break;
            }
        }
        return out;
    }

    private void addConstraint(List<String> list, String constraint) {
        if (!list.contains(constraint)) {
            list.add(constraint);
        }
    }

    private boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private String fallback(Map<String, Object> snapshot, List<String> constraints, int days) {
        List<String> lines = new ArrayList<>();
        Map<String, Object> orders = asMap(snapshot.get("orders"));
        lines.add(String.format("近%d天订单 %s 单，有效订单(已完成) %s 单，GMV ¥%.2f，完成率 %.1f%%，客单价 ¥%.2f。",
                days, value(orders, "orderCount"), value(orders, "validOrderCount"),
                num(value(orders, "gmv")), num(value(orders, "completionRate")),
                num(value(orders, "avgOrderAmount"))));
        List<Map<String, Object>> top = asList(snapshot.get("topDishes"));
        if (!top.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < top.size() && i < 3; i++) {
                parts.add(top.get(i).get("name") + "×" + top.get(i).get("quantity"));
            }
            lines.add("热销 Top：" + String.join("、", parts) + "。");
        }
        List<Map<String, Object>> slow = asList(snapshot.get("slowDishes"));
        if (!slow.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < slow.size() && i < 5; i++) {
                names.add(String.valueOf(slow.get(i).get("name")));
            }
            lines.add("近" + days + "天零销量在售菜品：" + String.join("、", names) + "。");
        }
        if (constraints != null && !constraints.isEmpty()) {
            lines.add("已记录你的约束：" + String.join("、", constraints) + "，后续建议会遵守。");
        }
        lines.add("当前 AI 模型不可用，以上为基于确定性数据的摘要，稍后可点发送重试生成建议。");
        return String.join("\n", lines);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asList(Object value) {
        if (!(value instanceof List)) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : (List<Object>) value) {
            if (item instanceof Map) {
                out.add((Map<String, Object>) item);
            }
        }
        return out;
    }

    private Object value(Map<String, Object> map, String key) {
        return map == null ? null : map.get(key);
    }

    private double num(Object value) {
        if (value == null) {
            return 0.0;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception e) {
            return 0.0;
        }
    }

    private String truncate(String s, int len) {
        if (s == null) {
            return "";
        }
        return s.length() > len ? s.substring(0, len) + "…" : s;
    }
}
