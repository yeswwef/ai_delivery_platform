package com.sky.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.agent.entity.AgentAction;
import com.sky.agent.mapper.AgentActionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AgentActionService {

    public interface ActionCallback {
        Map<String, Object> run() throws Exception;
    }

    @Autowired
    private AgentActionMapper mapper;
    @Autowired
    private ObjectMapper objectMapper;

    @Transactional
    public Map<String, Object> executeOnce(Long runId, Integer stepNo, String actionType,
                                           Long userId, ActionCallback callback) {
        String key = runId + ":" + stepNo + ":" + actionType;
        AgentAction action = mapper.findByKey(key);
        if (action != null && "SUCCESS".equals(action.getStatus())) {
            return read(action.getResponseJson());
        }
        if (action == null) {
            action = AgentAction.builder()
                    .runId(runId).stepNo(stepNo).actionType(actionType)
                    .idempotencyKey(key).status("RUNNING")
                    .requestJson("{}").operator(String.valueOf(userId))
                    .build();
            mapper.insert(action);
            action = mapper.findByKey(key);
        } else {
            action.setStatus("RUNNING");
            mapper.finish(action.getId(), "RUNNING", null, null);
        }
        try {
            Map<String, Object> result = callback.run();
            mapper.finish(action.getId(), "SUCCESS", write(result), null);
            return result;
        } catch (RuntimeException e) {
            mapper.finish(action.getId(), "FAILED", null, truncate(e.getMessage()));
            throw e;
        } catch (Exception e) {
            mapper.finish(action.getId(), "FAILED", null, truncate(e.getMessage()));
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    public java.util.List<AgentAction> listByRun(Long runId) {
        return mapper.listByRun(runId);
    }

    private Map<String, Object> read(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return new LinkedHashMap<>();
            }
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 480 ? value.substring(0, 480) : value;
    }
}
