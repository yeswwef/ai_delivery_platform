package com.sky.ai.router;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Router 的一次结构化判断。Step 2 只写影子记录，不参与执行。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RouteDecision {

    /** DIRECT / RAG / TOOL / WORKFLOW / CLARIFY / HANDOFF */
    private String route;

    /** 业务意图，沿用现有 intent 标签 */
    private String intent;

    /** 0~1 */
    private double confidence;

    /** 可读的判断原因 */
    private String reason;

    /** 预留：订单号/门店/人数等槽位 */
    private Map<String, Object> slots;

    /** Step4：当前问题涉及的业务领域，如 ORDER/MENU/STORE/POLICY。 */
    private List<String> domains = new ArrayList<>();

    /** Step7 影子：规则/LLM 候选多领域是否本应升级 WORKFLOW，以及候选领域。 */
    private String shadowRoute;
    private List<String> shadowDomains = new ArrayList<>();
    private String shadowDiff;

    /** 领域来源：rule / llm / rule+llm / shadow-rule / shadow-llm。 */
    private String domainSource;
}
