package com.sky.agent.controller;

import com.sky.agent.service.AgentRefundAdminService;
import com.sky.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin/agent/refunds")
@RequiredArgsConstructor
public class AdminAgentRefundController {

    private final AgentRefundAdminService service;

    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false) String status) {
        return Result.success(service.list(status));
    }

    @PostMapping("/{id}/approve")
    public Result<Void> approve(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String operator = body == null ? "admin" : body.getOrDefault("operator", "admin");
        String remark = body == null ? "商家审核通过" : body.getOrDefault("remark", "商家审核通过");
        try {
            service.approve(id, operator, remark);
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        }
        return Result.success();
    }

    @PostMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String operator = body == null ? "admin" : body.getOrDefault("operator", "admin");
        String remark = body == null ? "商家驳回" : body.getOrDefault("remark", "商家驳回");
        try {
            service.reject(id, operator, remark);
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        }
        return Result.success();
    }
}
