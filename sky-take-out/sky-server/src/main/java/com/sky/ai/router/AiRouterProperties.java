package com.sky.ai.router;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Router 灰度配置。Step 1 只读取，不改变现有问答行为。
 */
@Data
@Component
@ConfigurationProperties(prefix = "sky.ai.router")
public class AiRouterProperties {

    /** 总开关；关闭时完全走旧链路 */
    private boolean enabled = false;

    /** 影子模式：只记录 Router 判断，不切换执行 */
    private boolean shadow = true;

    /** Tool 影子：Router 判 TOOL 时执行 ToolHandler，但只落 trace，不影响用户答案 */
    private boolean toolShadow = false;

    /** 低于该置信度不直接执行 */
    private double confidenceThreshold = 0.75;

    /** 规则/分类器不确定时是否允许调用 LLM Router */
    private boolean llmFallback = true;

    /** 每条 Route 的灰度开关 */
    private Map<String, Boolean> routes = new LinkedHashMap<>();

    /** 按工具族灰度：store / menu / order / cart / combo / place-order */
    private Map<String, Boolean> tools = new LinkedHashMap<>();

    public boolean routeEnabled(String route) {
        if (route == null || routes == null) {
            return false;
        }
        return Boolean.TRUE.equals(routes.get(route.toLowerCase()));
    }

    /**
     * Tool 路由内部按工具族灰度。未配置的工具族默认关闭，回退旧链路。
     */
    public boolean toolEnabled(String intent) {
        if (intent == null || tools == null) {
            return false;
        }
        String key = intent.toUpperCase();
        String tool;
        if (key.startsWith("STORE")) {
            tool = "store";
        } else if (key.startsWith("MENU")) {
            tool = "menu";
        } else if (key.startsWith("ORDER")) {
            tool = "order";
        } else if ("CART".equals(key) || "ADD_ITEM".equals(key)) {
            tool = "cart";
        } else if ("COMBO".equals(key)) {
            tool = "combo";
        } else if ("PLACE_ORDER".equals(key)) {
            tool = "place-order";
        } else {
            return false;
        }
        return Boolean.TRUE.equals(tools.get(tool));
    }
}
