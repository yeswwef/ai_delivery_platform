package com.sky.ai.workflow.controller;

import com.sky.ai.workflow.MultiAgentOrchestrator;
import com.sky.ai.workflow.WorkflowResult;
import com.sky.context.BaseContext;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phase 4 Step 4：多 Agent 工作流的恢复接口。
 *
 * <p>只允许当前登录用户恢复自己的 run；CAS/幂等控制由 {@link MultiAgentOrchestrator#resume}
 * 与 WorkflowRepository 完成。版本号可通过 If-Match 头（推荐）或 expectedVersion 参数传入。</p>
 */
@RestController
@RequestMapping("/user/ai/workflow/runs")
public class WorkflowResumeController {

    @Autowired
    private MultiAgentOrchestrator multiAgentOrchestrator;

    @PostMapping("/{runId}/resume")
    public Result<Map<String, Object>> resume(
            @PathVariable("runId") Long runId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @RequestParam(value = "expectedVersion", required = false) Integer expectedVersion) {
        Integer version = parseVersion(ifMatch);
        if (version == null) {
            version = expectedVersion;
        }
        WorkflowResult result = multiAgentOrchestrator.resume(
                runId, BaseContext.getCurrentId(), version);
        Map<String, Object> out = new LinkedHashMap<>(result.toMap());
        out.put("workflowRunId", result.getRunId());
        out.put("traceId", result.getTraceId());
        out.put("needHuman", result.isNeedHuman());
        out.put("humanTaskId", result.getHumanTaskId());
        return Result.success(out);
    }

    private Integer parseVersion(String ifMatch) {
        if (!StringUtils.hasText(ifMatch)) {
            return null;
        }
        String value = ifMatch.trim();
        if ("*".equals(value)) {
            return null;
        }
        if (value.startsWith("W/")) {
            value = value.substring(2).trim();
        }
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        try {
            int version = Integer.parseInt(value);
            if (version < 0) {
                throw new BaseException("If-Match 版本号不能为负数");
            }
            return version;
        } catch (NumberFormatException e) {
            throw new BaseException("If-Match 版本号格式不正确: " + ifMatch);
        }
    }
}
