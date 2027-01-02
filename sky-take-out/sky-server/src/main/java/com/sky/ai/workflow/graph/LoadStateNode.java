package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;

import java.util.LinkedHashMap;
import java.util.Map;

public class LoadStateNode {

    public Map<String, Object> apply(OverAllState state) {
        Map<String, Object> out = new LinkedHashMap<>();
        String message = NodeValues.string(state, "message", "").trim();
        out.put("message", message);
        out.put("userId", NodeValues.longValue(state, "userId", 5L));
        Long storeId = NodeValues.longOrNull(state, "storeId");
        if (storeId != null) {
            out.put("storeId", storeId);
        }
        out.put("iterations", NodeValues.intValue(state, "iterations", 0));
        return out;
    }
}
