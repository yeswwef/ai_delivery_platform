package com.sky.service;

import java.util.Map;

/**
 * 商家 AI 参谋：只读数据 + 建议，不写业务表。
 */
public interface MerchantCopilotService {

    Map<String, Object> brief(int days);

    Map<String, Object> menuAdvice(int days);

    Map<String, Object> reviewInsights();

    Map<String, Object> campaignAdvice(int days);

    /**
     * 只返回确定性数据快照（不调用 LLM），供对话式参谋注入上下文。
     */
    Map<String, Object> snapshot(int days);
}
