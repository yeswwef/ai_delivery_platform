package com.sky.agent.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 商家/平台退款审核入口，实际业务逻辑统一由 UserRefundService 处理，避免两套状态机。
 */
@Service
@RequiredArgsConstructor
public class AgentRefundAdminService {

    private final UserRefundService userRefundService;

    public List<Map<String, Object>> list(String status) {
        return userRefundService.listForMerchant(status);
    }

    public String approve(Long id, String operator, String remark) {
        return userRefundService.approve(id, operator, remark);
    }

    public String reject(Long id, String operator, String remark) {
        return userRefundService.reject(id, operator, remark);
    }
}
