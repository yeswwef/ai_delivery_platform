package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.sky.agent.service.MultiAgentService;
import com.sky.ai.LlmClient;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
public class ComposeNode {

    private final MultiAgentService multiAgentService;
    private final LlmClient llmClient;

    public ComposeNode(MultiAgentService multiAgentService, LlmClient llmClient) {
        this.multiAgentService = multiAgentService;
        this.llmClient = llmClient;
    }

    public Map<String, Object> apply(OverAllState state) {
        String message = NodeValues.string(state, "message", "");
        List<Map<String, Object>> agents = NodeValues.agents(state);
        int successCount = 0;
        int failedCount = 0;
        Map<String, Object> firstSuccess = null;
        StringBuilder transcript = new StringBuilder();
        for (Map<String, Object> item : agents) {
            if ("SUCCESS".equals(item.get("status"))) {
                successCount++;
                if (firstSuccess == null) {
                    firstSuccess = item;
                }
                transcript.append("【").append(item.get("roleName")).append("】\n")
                        .append(item.get("answer")).append("\n\n");
            } else {
                failedCount++;
                transcript.append("【").append(item.get("roleName")).append("】暂无结果\n\n");
            }
        }
        boolean composerFailed = false;
        String finalAnswer = "";
        if (successCount > 0 && firstSuccess != null) {
            try {
                finalAnswer = multiAgentService.compactAnswer(llmClient.chat(
                        multiAgentService.composerPrompt(),
                        "用户问题：" + message + "\n\n专家意见：\n" + transcript));
            } catch (Exception e) {
                composerFailed = true;
                log.warn("workflow graph composer failed: {}", e.getMessage());
            }
            if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
                composerFailed = true;
                finalAnswer = multiAgentService.compactAnswer(String.valueOf(firstSuccess.get("answer")));
            }
        }
        if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
            composerFailed = true;
            finalAnswer = "暂时无法完成多专家分析，请稍后重试或转人工。";
        }
        boolean degraded = successCount == 0 || failedCount > 0 || composerFailed;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answer", finalAnswer);
        out.put("degraded", degraded);
        out.put("status", degraded ? "DEGRADED" : "SUCCEEDED");
        out.put("successCount", successCount);
        out.put("failedCount", failedCount);
        return out;
    }
}
