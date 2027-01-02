package com.sky.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.ai.LlmClient;
import com.sky.dto.AiChatDTO;
import com.sky.mapper.AiOpsMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * P3.4 AI 运行观测与评测。
 */
@Slf4j
@Service
public class AiOpsService {

    @Autowired
    private AiOpsMapper aiOpsMapper;
    @Autowired
    private AiService aiService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired(required = false)
    private LlmClient llmClient;
    @Autowired(required = false)
    private com.sky.ai.router.AiRouterProperties routerProperties;
    @Value("${sky.ai.eval.judge-enabled:true}")
    private boolean judgeEnabled;

    public Map<String, Object> overview() {
        Map<String, Object> data = aiOpsMapper.overview();
        if (data == null) {
            data = new LinkedHashMap<>();
        }
        data.put("feedback", aiOpsMapper.listFeedback(10));
        data.put("evalRuns", aiOpsMapper.listEvalRuns(5));
        return data;
    }

    public List<Map<String, Object>> runs(int limit) {
        return aiOpsMapper.listRuns(Math.max(1, Math.min(limit, 100)));
    }

    public Map<String, Object> runDetail(Long id) {
        Map<String, Object> run = aiOpsMapper.getRun(id);
        if (run == null) {
            return null;
        }
        run.put("tools", aiOpsMapper.listToolsByRun(id));
        return run;
    }

    /**
     * Step 6：Router 影子/灰度报告。基于 ai_run 的 route/handler/latency 聚合。
     */
    public Map<String, Object> routerReport() {
        List<Map<String, Object>> runs = aiOpsMapper.listRuns(10000);
        Map<String, Integer> routes = new LinkedHashMap<>();
        Map<String, Integer> handlers = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> confusion = new LinkedHashMap<>();
        Map<String, Integer> verifyIssueStats = new LinkedHashMap<>();
        List<Integer> latencies = new ArrayList<>();
        Map<String, Integer> shadowRoutes = new LinkedHashMap<>();
        int covered = 0;
        int verifierFailed = 0;
        int shadowTotal = 0;
        int shadowSame = 0;
        int shadowDiff = 0;
        for (Map<String, Object> run : runs) {
            String route = run.get("route") == null ? null : String.valueOf(run.get("route"));
            String handler = run.get("handler") == null ? null : String.valueOf(run.get("handler"));
            String intent = run.get("intent") == null ? null : String.valueOf(run.get("intent"));
            if (route != null && !route.trim().isEmpty() && !"null".equals(route)) {
                covered++;
                routes.merge(route, 1, Integer::sum);
                if (intent != null && !intent.trim().isEmpty() && !"null".equals(intent)) {
                    confusion.computeIfAbsent(intent, k -> new LinkedHashMap<>())
                            .merge(route, 1, Integer::sum);
                }
            }
            if (handler != null && !handler.trim().isEmpty() && !"null".equals(handler)) {
                handlers.merge(handler, 1, Integer::sum);
            }
            Object shadowRouteValue = run.get("shadowRoute");
            if (shadowRouteValue != null && !String.valueOf(shadowRouteValue).trim().isEmpty()
                    && !"null".equals(String.valueOf(shadowRouteValue))) {
                String shadowRoute = String.valueOf(shadowRouteValue).trim();
                shadowTotal++;
                shadowRoutes.merge(shadowRoute, 1, Integer::sum);
                if (shadowRoute.equalsIgnoreCase(route)) shadowSame++; else shadowDiff++;
            }
            Object verified = run.get("verified");
            boolean passed = verified == null
                    || (verified instanceof Number && ((Number) verified).intValue() == 1)
                    || Boolean.TRUE.equals(verified);
            if (!passed) {
                verifierFailed++;
                String issues = run.get("verifyIssues") == null ? null : String.valueOf(run.get("verifyIssues"));
                if (issues != null && !issues.trim().isEmpty() && !"null".equals(issues)) {
                    for (String issue : issues.split(";")) {
                        if (!issue.trim().isEmpty()) {
                            verifyIssueStats.merge(issue.trim(), 1, Integer::sum);
                        }
                    }
                }
            }
            Object latency = run.get("latencyMs");
            if (latency instanceof Number) {
                latencies.add(((Number) latency).intValue());
            }
        }
        latencies.sort(Integer::compareTo);
        int p95 = latencies.isEmpty() ? 0
                : latencies.get(Math.min(latencies.size() - 1, (int) Math.ceil(latencies.size() * 0.95) - 1));
        long avg = latencies.isEmpty() ? 0
                : Math.round(latencies.stream().mapToInt(Integer::intValue).average().orElse(0));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalRuns", runs.size());
        out.put("routeCovered", covered);
        out.put("routeCoverage", runs.isEmpty() ? 0 : Math.round(covered * 1000.0 / runs.size()) / 10.0);
        out.put("avgLatency", avg);
        out.put("p95Latency", p95);
        out.put("routes", routes);
        out.put("handlers", handlers);
        out.put("verifierFailed", verifierFailed);
        out.put("verifierPassed", runs.size() - verifierFailed);
        out.put("verifierFailureRate", runs.isEmpty() ? 0
                : Math.round(verifierFailed * 1000.0 / runs.size()) / 10.0);
        out.put("verifyIssueStats", verifyIssueStats);
        out.put("confusionMatrix", confusion);
        out.put("shadowTotal", shadowTotal);
        out.put("shadowSame", shadowSame);
        out.put("shadowDiff", shadowDiff);
        out.put("shadowRouteStats", shadowRoutes);
        out.put("multiIntentEnabled", routerProperties != null
                && routerProperties.getMultiIntent() != null && routerProperties.getMultiIntent().isEnabled());
        out.put("multiIntentShadow", routerProperties != null
                && routerProperties.getMultiIntent() != null && routerProperties.getMultiIntent().isShadow());
        out.put("llmMultiLabelEnabled", routerProperties != null
                && routerProperties.getLlmMultiLabel() != null && routerProperties.getLlmMultiLabel().isEnabled());
        out.put("latestEval", aiOpsMapper.listEvalRuns(1));
        return out;
    }

    /** 评测专用账号：会话/消息/run 都落在这个账号下，评测跑完即清理，不污染真实会话与统计。 */
    public static final long EVAL_USER_ID = 900000001L;

    private static final String[] FALLBACK_PHRASES = {
            "抱歉，我暂时没想好", "这个问题我暂时无法确认", "专家未返回结果",
            "复杂任务暂时不可用", "当前门店上下文缺失", "换个问法", "我暂时无法确认"
    };

    public Map<String, Object> runEval(String split) {
        List<Map<String, Object>> cases = aiOpsMapper.listEvalCases(split);
        List<Map<String, Object>> details = new ArrayList<>();
        Map<String, int[]> byCategory = new LinkedHashMap<>();
        List<String> failedCases = new ArrayList<>();
        int passed = 0;
        long latencySum = 0;
        int judgeFallbackCount = 0;
        int needsReviewCount = 0;
        for (Map<String, Object> c : cases) {
            String question = String.valueOf(c.get("question"));
            String expectedIntent = str(c.get("expectedIntent"));
            String expectedTool = str(c.get("expectedTool"));
            String expectedKeyword = str(c.get("expectedKeyword"));
            String category = str(c.get("category"));
            Long storeId = num(c.get("storeId"), 1L);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("caseKey", c.get("caseKey"));
            item.put("question", question);
            item.put("category", category);
            long t0 = System.currentTimeMillis();
            try {
                AiChatDTO dto = new AiChatDTO();
                dto.setMessage(question);
                dto.setStoreId(storeId);
                Map<String, Object> result = aiService.chat(EVAL_USER_ID, dto);
                int latency = (int) (System.currentTimeMillis() - t0);
                latencySum += latency;
                String answer = str(result.get("answer"));
                String intent = str(result.get("intent"));
                String firstTool = "";
                Object tools = result.get("toolCalls");
                if (tools instanceof List && !((List<?>) tools).isEmpty()) {
                    Object first = ((List<?>) tools).get(0);
                    if (first instanceof Map) {
                        firstTool = str(((Map<?, ?>) first).get("name"));
                    }
                }
                boolean intentOk = expectedIntent.isEmpty() || expectedIntent.equals(intent)
                        || ("PLACE_ORDER".equals(expectedIntent) && "orderConfirm".equals(intent))
                        || ("GENERAL".equals(expectedIntent) && ("agent".equals(intent) || "knowledge".equals(intent)));
                boolean toolOk = expectedTool.isEmpty() || expectedTool.equals(firstTool)
                        || String.valueOf(tools).contains(expectedTool);
                List<String> failReasons = new ArrayList<>();
                boolean keywordOk = keywordOk(expectedKeyword, answer);
                if (!keywordOk) {
                    failReasons.add("关键词缺失:" + expectedKeyword);
                }
                boolean qualityOk = qualityOk(answer, expectedIntent);
                if (!qualityOk) {
                    failReasons.add(qualityReason(answer, expectedIntent));
                }
                if (answer.trim().isEmpty()) {
                    qualityOk = false;
                }
                Boolean judgeOk = null;
                String judgeReason = "";
                String judgeStatus = "SKIPPED";
                String judgeSource = "NONE";
                boolean needsReview = false;
                String answerPoints = str(c.get("answerPoints"));
                if (judgeEnabled && !answerPoints.isEmpty()) {
                    Map<String, Object> judged = judge(question, answer, answerPoints);
                    String llmStatus = str(judged.get("status"));
                    judgeReason = str(judged.get("reason"));
                    if ("PASS".equals(llmStatus)) {
                        judgeOk = true;
                        judgeStatus = "PASS";
                        judgeSource = "LLM";
                    } else if ("FAIL".equals(llmStatus)) {
                        judgeOk = false;
                        judgeStatus = "FAIL";
                        judgeSource = "LLM";
                        failReasons.add("llm判分:" + (judgeReason.isEmpty() ? "不满足验收要点" : judgeReason));
                    } else {
                        judgeSource = "RULE_FALLBACK";
                        needsReview = true;
                        judgeFallbackCount++;
                        String llmGap = llmStatus + (judgeReason.isEmpty() ? "" : ":" + judgeReason);
                        boolean ruleOk = intentOk && toolOk && keywordOk && qualityOk && !answer.trim().isEmpty();
                        if (ruleOk) {
                            judgeOk = true;
                            judgeStatus = "RULE_PASS";
                            judgeReason = "LLM判分不可用(" + llmGap + ")，已按意图/工具/关键词/质量规则复核通过，需人工复核";
                        } else {
                            judgeOk = false;
                            judgeStatus = "RULE_FAIL";
                            judgeReason = "LLM判分不可用(" + llmGap + ")，规则复核未通过:"
                                    + ruleRejectReason(intentOk, toolOk, keywordOk, qualityOk,
                                    expectedIntent, expectedKeyword, expectedTool, answer, intent);
                            failReasons.add(judgeReason);
                        }
                    }
                }
                if (needsReview) {
                    needsReviewCount++;
                }
                item.put("answerPoints", answerPoints);
                item.put("judgeOk", judgeOk);
                item.put("judgeStatus", judgeStatus);
                item.put("judgeSource", judgeSource);
                item.put("needsReview", needsReview);
                item.put("judgeReason", judgeReason);
                boolean ok = intentOk && toolOk && keywordOk && qualityOk
                        && !Boolean.FALSE.equals(judgeOk)
                        && !answer.trim().isEmpty() && failReasons.isEmpty();
                if (!ok) {
                    failReasons.add(0, "intent=" + intent + ",tool=" + firstTool);
                    failedCases.add(str(c.get("caseKey")));
                }
                item.put("intent", intent);
                item.put("tool", firstTool);
                item.put("latencyMs", latency);
                item.put("answer", answer.length() > 200 ? answer.substring(0, 200) : answer);
                item.put("intentOk", intentOk);
                item.put("toolOk", toolOk);
                item.put("keywordOk", keywordOk);
                item.put("qualityOk", qualityOk);
                item.put("failReasons", failReasons);
                item.put("passed", ok);
                if (ok) {
                    passed++;
                }
            } catch (Exception e) {
                log.warn("eval case failed: {}", question, e);
                item.put("passed", false);
                item.put("error", e.getMessage());
                failReasons0(item, e.getMessage());
                failedCases.add(str(c.get("caseKey")));
            }
            details.add(item);
            int[] stat = byCategory.computeIfAbsent(category.isEmpty() ? "未分类" : category, k -> new int[2]);
            stat[1]++;
            if (Boolean.TRUE.equals(item.get("passed"))) {
                stat[0]++;
            }
        }
        int total = cases.size();
        double score = total == 0 ? 0 : Math.round(passed * 10000.0 / total) / 100.0;
        String runNo = "EV" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String detailJson;
        Map<String, Object> categoryStats = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : byCategory.entrySet()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("total", e.getValue()[1]);
            one.put("passed", e.getValue()[0]);
            one.put("score", e.getValue()[1] == 0 ? 0
                    : Math.round(e.getValue()[0] * 10000.0 / e.getValue()[1]) / 100.0);
            categoryStats.put(e.getKey(), one);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("runNo", runNo);
        summary.put("split", split == null || split.isEmpty() ? "all" : split);
        summary.put("total", total);
        summary.put("passed", passed);
        summary.put("score", score);
        summary.put("avgLatencyMs", total == 0 ? 0 : latencySum / total);
        summary.put("judgeFallback", judgeFallbackCount);
        summary.put("needsReview", needsReviewCount);
        summary.put("byCategory", categoryStats);
        summary.put("failedCases", failedCases);
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("summary", summary);
            payload.put("details", details);
            detailJson = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            detailJson = "[]";
        }
        aiOpsMapper.insertEvalRun(runNo, total, passed, score, detailJson);
        cleanupEvalArtifacts();
        Map<String, Object> out = new LinkedHashMap<>(summary);
        out.put("details", details);
        return out;
    }

    private void failReasons0(Map<String, Object> item, String error) {
        List<String> reasons = new ArrayList<>();
        reasons.add("EXCEPTION:" + (error == null ? "" : error));
        item.put("failReasons", reasons);
    }

    /** 关键词支持「| 或」与「& 且」两种写法。 */
    private boolean keywordOk(String expectedKeyword, String answer) {
        if (expectedKeyword.isEmpty()) {
            return true;
        }
        for (String group : expectedKeyword.split("\\|")) {
            if (group.trim().isEmpty()) {
                continue;
            }
            boolean all = true;
            for (String part : group.split("&")) {
                if (!part.trim().isEmpty() && !answer.contains(part.trim())) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    /** 质量闸门：兜底话术、markdown 泄漏、空壳回答，都不算通过。 */
    private boolean qualityOk(String answer, String expectedIntent) {
        return qualityReason(answer, expectedIntent).isEmpty();
    }

    private String qualityReason(String answer, String expectedIntent) {
        String text = answer == null ? "" : answer;
        if (text.trim().isEmpty()) {
            return "空回答";
        }
        boolean handoffExpected = "HANDOFF".equals(expectedIntent) || "UNSURE".equals(expectedIntent);
        if (!handoffExpected) {
            for (String phrase : FALLBACK_PHRASES) {
                if (text.contains(phrase)) {
                    return "兜底话术:" + phrase;
                }
            }
        }
        if (text.contains("## ") || text.contains("答：") || text.startsWith("答：")) {
            return "markdown泄漏";
        }
        if (text.contains("\n| ") || text.contains("|---|---|")) {
            return "markdown表格泄漏";
        }
        return "";
    }

    private Long num(Object value, Long fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (Exception e) {
            return fallback;
        }
    }

    private String ruleRejectReason(boolean intentOk, boolean toolOk, boolean keywordOk,
                                    boolean qualityOk, String expectedIntent, String expectedKeyword,
                                    String expectedTool, String answer, String actualIntent) {
        List<String> reasons = new ArrayList<>();
        if (!intentOk) {
            reasons.add("意图不匹配(" + actualIntent + "!=" + expectedIntent + ")");
        }
        if (!toolOk) {
            reasons.add("工具不匹配(" + expectedTool + ")");
        }
        if (!keywordOk) {
            reasons.add("关键词缺失(" + expectedKeyword + ")");
        }
        if (!qualityOk) {
            String quality = qualityReason(answer, expectedIntent);
            reasons.add("质量不合格(" + (quality.isEmpty() ? "answer" : quality) + ")");
        }
        if (answer.trim().isEmpty()) {
            reasons.add("答案为空的兜底规则");
        }
        return reasons.isEmpty() ? "未知" : String.join(";", reasons);
    }

    /** 清理评测账号产生的会话/消息/run/slot，避免污染真实统计。 */
    /**
     * LLM 二评：只判“答案是否满足验收要点”，输出 PASS/FAIL + 不超过30字理由。
     * 返回三态 status：PASS/FAIL 为正常判分；UNAVAILABLE/EMPTY/UNPARSEABLE/ERROR 表示判分不可用，由调用方规则兜底。
     */
    private Map<String, Object> judge(String question, String answer, String points) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", null);
        out.put("status", "UNAVAILABLE");
        out.put("reason", "");
        if (llmClient == null) {
            out.put("status", "NO_CLIENT");
            out.put("reason", "LLM Judge 客户端不存在");
            return out;
        }
        if (!llmClient.enabled()) {
            out.put("status", "DISABLED");
            out.put("reason", "LLM 未启用");
            return out;
        }
        try {
            String system = "你是外卖点餐机器人的答案质检员。判断【答案】是否满足【验收要点】。"
                    + "只输出 PASS 或 FAIL，然后换行写不超过30字的理由；不要输出其它内容。";
            String user = "【用户问题】" + question + "\n【答案】" + answer + "\n【验收要点】" + points;
            String reply = llmClient.chat(system, user);
            if (reply == null || reply.trim().isEmpty()) {
                out.put("status", "EMPTY");
                out.put("reason", "LLM Judge 返回空");
                return out;
            }
            String text = reply.trim();
            String upper = text.toUpperCase(Locale.ROOT);
            boolean pass = upper.startsWith("PASS");
            boolean fail = upper.startsWith("FAIL");
            if (!pass && !fail) {
                out.put("status", "UNPARSEABLE");
                out.put("reason", "LLM Judge 输出无法解析");
                return out;
            }
            out.put("ok", pass);
            out.put("status", pass ? "PASS" : "FAIL");
            out.put("reason", text.replace("\n", " ").substring(0, Math.min(60, text.length())));
        } catch (Exception e) {
            log.warn("eval judge failed: {}", question, e);
            out.put("status", "ERROR");
            out.put("reason", "LLM Judge 调用异常");
        }
        return out;
    }

    private void cleanupEvalArtifacts() {
        try {
            aiOpsMapper.deleteEvalSlots(EVAL_USER_ID);
            aiOpsMapper.deleteEvalMessages(EVAL_USER_ID);
            aiOpsMapper.deleteEvalRuns(EVAL_USER_ID);
            aiOpsMapper.deleteEvalConversations(EVAL_USER_ID);
        } catch (Exception e) {
            log.warn("eval cleanup failed", e);
        }
    }

    public List<Map<String, Object>> evalRuns(int limit) {
        return aiOpsMapper.listEvalRuns(Math.max(1, Math.min(limit, 50)));
    }

    public void feedback(Long runId, Long conversationId, Long messageId, Long userId,
                         String rating, String comment) {
        aiOpsMapper.insertFeedback(runId, conversationId, messageId, userId,
                rating == null ? "UNKNOWN" : rating, comment);
    }

    public Map<String, Object> feedbackToEval(Long feedbackId) {
        Map<String, Object> fb = aiOpsMapper.getFeedback(feedbackId);
        if (fb == null) {
            throw new IllegalStateException("反馈不存在");
        }
        Long runId = fb.get("runId") == null ? null : Long.valueOf(String.valueOf(fb.get("runId")));
        String question = runId == null ? null : aiOpsMapper.getQuestionByRunId(runId);
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalStateException("该反馈关联不到用户问题");
        }
        String intent = str(fb.get("intent"));
        String tool = str(fb.get("toolName"));
        if ("agent".equals(tool) || "identity".equals(tool)) {
            tool = "";
        }
        String caseKey = "feedback_" + feedbackId;
        aiOpsMapper.insertEvalCaseFromFeedback(caseKey, question, intent, tool);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("caseKey", caseKey);
        out.put("question", question);
        out.put("expectedIntent", intent);
        out.put("expectedTool", tool);
        return out;
    }

    private String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
