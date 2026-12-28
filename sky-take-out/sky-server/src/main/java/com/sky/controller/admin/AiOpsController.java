package com.sky.controller.admin;

import com.sky.result.Result;
import com.sky.service.AiOpsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import com.sky.security.RequirePermission;

/**
 * P3.4 AI 运营台接口。
 */
@Slf4j
@RestController
@RequestMapping("/admin/ai/ops")
@RequirePermission("platform:cross-store")
public class AiOpsController {

    @Autowired
    private AiOpsService aiOpsService;

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview() {
        return Result.success(aiOpsService.overview());
    }

    @GetMapping("/runs")
    public Result<List<Map<String, Object>>> runs(@RequestParam(defaultValue = "50") int limit) {
        return Result.success(aiOpsService.runs(limit));
    }

    @GetMapping("/runs/{id}")
    public Result<Map<String, Object>> run(@PathVariable Long id) {
        return Result.success(aiOpsService.runDetail(id));
    }

    @GetMapping("/router-report")
    public Result<Map<String, Object>> routerReport() {
        return Result.success(aiOpsService.routerReport());
    }

    @PostMapping("/eval/run")
    public Result<Map<String, Object>> eval(@RequestParam(required = false) String split) {
        return Result.success(aiOpsService.runEval(split));
    }

    @GetMapping("/eval/runs")
    public Result<List<Map<String, Object>>> evalRuns(@RequestParam(defaultValue = "10") int limit) {
        return Result.success(aiOpsService.evalRuns(limit));
    }

    @PostMapping("/feedback")
    public Result<String> feedback(@RequestBody Map<String, Object> body) {
        aiOpsService.feedback(
                longValue(body.get("runId")),
                longValue(body.get("conversationId")),
                longValue(body.get("messageId")),
                longValue(body.get("userId")),
                body.get("rating") == null ? null : String.valueOf(body.get("rating")),
                body.get("comment") == null ? null : String.valueOf(body.get("comment")));
        return Result.success("ok");
    }

    @PostMapping("/feedback/{id}/to-eval")
    public Result<Map<String, Object>> feedbackToEval(@PathVariable Long id) {
        return Result.success(aiOpsService.feedbackToEval(id));
    }

    private Long longValue(Object value) {
        if (value == null || String.valueOf(value).isEmpty()) {
            return null;
        }
        return Long.valueOf(String.valueOf(value));
    }
}
