package com.sky.agent.controller;

import com.sky.agent.service.AgentService;
import com.sky.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.sky.security.RequirePermission;

/**
 * P4.4 多智能体路由与评测：只做专家路由演示，不执行真实写操作。
 */
@RestController
@RequestMapping("/admin/agent/team")
@RequirePermission("ai:ops")
public class AdminAgentTeamController {

    @Autowired
    private AgentService agentService;

    @GetMapping
    public Result<List<Map<String, Object>>> team() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(member("ORDER_AGENT", "订单专家", "取消订单/下单/订单定位"));
        list.add(member("URGE_AGENT", "履约专家", "催单/履约跟进"));
        list.add(member("REFUND_AGENT", "售后专家", "退款申请/售后审核"));
        list.add(member("GENERAL", "通用助手", "地址/其他/兜底"));
        return Result.success(list);
    }

    @GetMapping("/eval")
    public Result<List<Map<String, Object>>> eval() {
        return Result.success(agentService.evalTeam());
    }

    private Map<String, Object> member(String code, String name, String scope) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("name", name);
        m.put("scope", scope);
        return m;
    }
}
