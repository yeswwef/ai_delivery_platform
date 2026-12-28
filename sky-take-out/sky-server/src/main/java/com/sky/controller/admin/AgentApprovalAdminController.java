package com.sky.controller.admin;

import com.sky.agent.service.AgentService;
import com.sky.context.BaseContext;
import com.sky.entity.Employee;
import com.sky.mapper.EmployeeMapper;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.service.AuditLogService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * AI 写操作审批队列（后台）。
 * 独立控制器以避免 AiOpsController 的类级 ai:ops 权限覆盖 approval:manage。
 */
@Slf4j
@RestController
@RequestMapping("/admin/ai/ops/approvals")
@RequirePermission("platform:cross-store")
public class AgentApprovalAdminController {

    @Autowired
    private AgentService agentService;
    @Autowired
    private AuditLogService auditLogService;
    @Autowired
    private EmployeeMapper employeeMapper;

    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false, defaultValue = "PENDING") String status) {
        try {
            return Result.success(agentService.listApprovalRuns(status));
        } catch (Exception e) {
            log.warn("查询审批队列失败: {}", e.getMessage());
            return Result.error(e.getMessage() == null ? "查询审批队列失败" : e.getMessage());
        }
    }

    @PostMapping("/{id}/approve")
    public Result<Map<String, Object>> approve(@PathVariable Long id,
                                               @RequestBody(required = false) Map<String, String> body) {
        Long approverId = BaseContext.getCurrentId();
        String approverName = resolveApproverName(approverId, body);
        String comment = body == null ? null : body.get("comment");
        auditLogService.log("APPROVAL_APPROVE", "agent_run", String.valueOf(id), "BEFORE");
        try {
            Map<String, Object> result = agentService.approveByAdmin(id, approverId, approverName, comment);
            auditLogService.log("APPROVAL_APPROVE", "agent_run", String.valueOf(id), "SUCCESS");
            return Result.success(result);
        } catch (Exception e) {
            auditLogService.log("APPROVAL_APPROVE", "agent_run", String.valueOf(id), "FAIL");
            log.warn("审批通过失败 run={}: {}", id, e.getMessage());
            return Result.error(e.getMessage() == null ? "审批通过失败" : e.getMessage());
        }
    }

    @PostMapping("/{id}/reject")
    public Result<Map<String, Object>> reject(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, String> body) {
        Long approverId = BaseContext.getCurrentId();
        String approverName = resolveApproverName(approverId, body);
        String comment = body == null ? null : body.get("comment");
        auditLogService.log("APPROVAL_REJECT", "agent_run", String.valueOf(id), "BEFORE");
        try {
            Map<String, Object> result = agentService.rejectByAdmin(id, approverId, approverName, comment);
            auditLogService.log("APPROVAL_REJECT", "agent_run", String.valueOf(id), "SUCCESS");
            return Result.success(result);
        } catch (Exception e) {
            auditLogService.log("APPROVAL_REJECT", "agent_run", String.valueOf(id), "FAIL");
            log.warn("审批驳回失败 run={}: {}", id, e.getMessage());
            return Result.error(e.getMessage() == null ? "审批驳回失败" : e.getMessage());
        }
    }

    private String resolveApproverName(Long approverId, Map<String, String> body) {
        if (body != null) {
            String name = body.get("approverName");
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        }
        if (approverId != null) {
            Employee employee = employeeMapper.getById(approverId);
            if (employee != null && employee.getName() != null && !employee.getName().trim().isEmpty()) {
                return employee.getName();
            }
        }
        return "管理员";
    }
}
