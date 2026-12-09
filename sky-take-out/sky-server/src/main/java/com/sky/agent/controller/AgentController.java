package com.sky.agent.controller;

import com.sky.agent.entity.AgentRun;
import com.sky.agent.service.AgentService;
import com.sky.context.BaseContext;
import com.sky.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/user/agent")
public class AgentController {

    @Autowired
    private AgentService agentService;

    @GetMapping("/runs")
    public Result<List<AgentRun>> runs() {
        return Result.success(agentService.list(BaseContext.getCurrentId()));
    }

    @PostMapping("/runs")
    public Result<AgentRun> create(@RequestBody Map<String, String> body) {
        return Result.success(agentService.create(BaseContext.getCurrentId(), body.get("message")));
    }

    @GetMapping("/runs/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(agentService.detail(BaseContext.getCurrentId(), id));
    }

    @PostMapping("/runs/{id}/select")
    public Result<Map<String, Object>> selectOrder(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        return Result.success(agentService.selectOrder(BaseContext.getCurrentId(), id, body.get("orderId")));
    }

    @PostMapping("/runs/{id}/approve")
    public Result<Map<String, Object>> approve(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String name = body == null || body.get("approverName") == null ? "用户本人" : body.get("approverName");
        String comment = body == null ? null : body.get("comment");
        return Result.success(agentService.approve(BaseContext.getCurrentId(), id, name, comment));
    }

    @PostMapping("/runs/{id}/cancel")
    public Result<Map<String, Object>> cancel(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String comment = body == null ? null : body.get("comment");
        return Result.success(agentService.cancel(BaseContext.getCurrentId(), id, comment));
    }
}
