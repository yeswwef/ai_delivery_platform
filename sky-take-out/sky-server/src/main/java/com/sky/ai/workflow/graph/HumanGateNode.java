package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phase 3 的人工门占位节点：只设置 needHuman 标记，不创建工单、不持久化；
 * 真正的暂停/审批/恢复在 Phase 5 接入。
 */
public class HumanGateNode {

    public Map<String, Object> apply(OverAllState state) {
        String answer = NodeValues.string(state, "answer", "");
        if (answer == null || answer.trim().isEmpty()) {
            answer = "暂时无法完成多专家分析，请稍后重试或转人工。";
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answer", answer);
        out.put("needHuman", true);
        out.put("status", "DEGRADED");
        return out;
    }
}
