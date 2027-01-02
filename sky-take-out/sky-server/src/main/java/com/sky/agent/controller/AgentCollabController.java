package com.sky.agent.controller;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.ai.workflow.MultiAgentOrchestrator;
import com.sky.ai.workflow.WorkflowState;
import com.sky.context.BaseContext;
import com.sky.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user/agent/collab")
public class AgentCollabController {

    @Autowired
    private MultiAgentOrchestrator multiAgentOrchestrator;

    @PostMapping
    public Result<Map<String, Object>> collab(@RequestBody Map<String, String> body) {
        return Result.success(multiAgentOrchestrator.orchestrate(WorkflowState.builder()
                .userId(BaseContext.getCurrentId())
                .storeId(BaseContext.getStoreId())
                .message(body.get("message"))
                .build()).toMap());
    }

    @GetMapping
    public Result<List<AgentCollabRun>> list() {
        return Result.success(multiAgentOrchestrator.listRuns(BaseContext.getCurrentId()));
    }
}
