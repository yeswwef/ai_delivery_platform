package com.sky.agent.controller;

import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.service.MultiAgentService;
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
    private MultiAgentService multiAgentService;

    @PostMapping
    public Result<Map<String, Object>> collab(@RequestBody Map<String, String> body) {
        return Result.success(multiAgentService.collab(BaseContext.getCurrentId(), body.get("message")));
    }

    @GetMapping
    public Result<List<AgentCollabRun>> list() {
        return Result.success(multiAgentService.list(BaseContext.getCurrentId()));
    }
}
