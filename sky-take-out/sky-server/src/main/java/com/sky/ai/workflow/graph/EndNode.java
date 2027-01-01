package com.sky.ai.workflow.graph;

import com.alibaba.cloud.ai.graph.OverAllState;

import java.util.LinkedHashMap;
import java.util.Map;

public class EndNode {

    public Map<String, Object> apply(OverAllState state) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("done", true);
        return out;
    }
}
