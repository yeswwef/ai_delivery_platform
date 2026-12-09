package com.sky.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.dto.AiChatDTO;
import com.sky.mapper.AiOpsMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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

    public Map<String, Object> runEval() {
        List<Map<String, Object>> cases = aiOpsMapper.listEvalCases();
        List<Map<String, Object>> details = new ArrayList<>();
        int passed = 0;
        for (Map<String, Object> c : cases) {
            String question = String.valueOf(c.get("question"));
            String expectedIntent = str(c.get("expectedIntent"));
            String expectedTool = str(c.get("expectedTool"));
            String expectedKeyword = str(c.get("expectedKeyword"));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("caseKey", c.get("caseKey"));
            item.put("question", question);
            try {
                AiChatDTO dto = new AiChatDTO();
                dto.setMessage(question);
                Map<String, Object> result = aiService.chat(5L, dto);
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
                boolean keywordOk = expectedKeyword.isEmpty() || answer.contains(expectedKeyword);
                boolean ok = intentOk && toolOk && keywordOk;
                item.put("intent", intent);
                item.put("tool", firstTool);
                item.put("answer", answer.length() > 160 ? answer.substring(0, 160) : answer);
                item.put("intentOk", intentOk);
                item.put("toolOk", toolOk);
                item.put("keywordOk", keywordOk);
                item.put("passed", ok);
                if (ok) {
                    passed++;
                }
            } catch (Exception e) {
                log.warn("eval case failed: {}", question, e);
                item.put("passed", false);
                item.put("error", e.getMessage());
            }
            details.add(item);
        }
        int total = cases.size();
        double score = total == 0 ? 0 : Math.round(passed * 10000.0 / total) / 100.0;
        String runNo = "EV" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String detailJson;
        try {
            detailJson = objectMapper.writeValueAsString(details);
        } catch (Exception e) {
            detailJson = "[]";
        }
        aiOpsMapper.insertEvalRun(runNo, total, passed, score, detailJson);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runNo", runNo);
        out.put("total", total);
        out.put("passed", passed);
        out.put("score", score);
        out.put("details", details);
        return out;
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
