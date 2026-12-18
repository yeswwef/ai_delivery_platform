package com.sky.agent.service;

import com.sky.agent.entity.AgentRun;

import java.util.List;
import java.util.Map;

public interface AgentService {
    AgentRun create(Long userId, String message);

    List<AgentRun> list(Long userId);

    Map<String, Object> detail(Long userId, Long id);

    Map<String, Object> selectOrder(Long userId, Long id, Long orderId);

    Map<String, Object> approve(Long userId, Long id, String approverName, String comment);

    Map<String, Object> cancel(Long userId, Long id, String comment);

    List<Map<String, Object>> listApprovalRuns(String status);

    Map<String, Object> approveByAdmin(Long id, Long approverId, String approverName, String comment);

    Map<String, Object> rejectByAdmin(Long id, Long approverId, String approverName, String comment);

    List<Map<String, Object>> evalTeam();
}
