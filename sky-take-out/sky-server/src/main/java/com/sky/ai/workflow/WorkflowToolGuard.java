package com.sky.ai.workflow;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Phase 2：多 Agent 工作流的工具权限守卫。
 *
 * 规则：
 * 1. 每个工作流角色只能看到/调用自己的白名单工具；
 * 2. 工具参数必须在该工具允许参数集合内；
 * 3. 参数里的 userId/storeId 必须与当前工作流上下文一致，避免跨用户/跨门店越权；
 * 4. audit 模式只记录审计日志不拦截，enforce 模式抛异常真正拒绝。
 *
 * 非工作流调用（role 为空）保持原有行为，不影响现有单 Agent / 流式对话。
 */
@Slf4j
@Component
public class WorkflowToolGuard {

    public static final String MODE_AUDIT = "audit";
    public static final String MODE_ENFORCE = "enforce";

    /** 角色 -> 允许使用的工具白名单。 */
    public static final Map<String, Set<String>> ROLE_TOOLS;

    /** 工具 -> 允许的参数 key 白名单。 */
    public static final Map<String, Set<String>> TOOL_ARGS;

    static {
        Map<String, Set<String>> roles = new LinkedHashMap<>();
        roles.put("ORDER", new LinkedHashSet<>(Arrays.asList(
                "getLatestOrder", "getCart", "findStores")));
        roles.put("REFUND", new LinkedHashSet<>(Arrays.asList(
                "getLatestOrder", "searchMenu")));
        roles.put("MENU", new LinkedHashSet<>(Arrays.asList(
                "searchMenu", "recommendCombo", "getStoreMenu", "getStorePromotion", "getStoreInfo")));
        roles.put("URGE", new LinkedHashSet<>(Arrays.asList(
                "getLatestOrder", "getStoreInfo")));
        roles.put("STORE", new LinkedHashSet<>(Arrays.asList(
                "findStores", "getStoreInfo", "getStoreMenu", "getStorePromotion")));
        roles.put("KNOWLEDGE", new LinkedHashSet<>(Arrays.asList(
                "searchPolicy", "searchMenu")));
        ROLE_TOOLS = java.util.Collections.unmodifiableMap(roles);

        Map<String, Set<String>> toolArgs = new LinkedHashMap<>();
        toolArgs.put("getLatestOrder", Set.of());
        toolArgs.put("getCart", Set.of());
        toolArgs.put("findStores", Set.of("keyword"));
        toolArgs.put("getStoreInfo", Set.of("storeId"));
        toolArgs.put("getStoreMenu", Set.of("storeId", "keyword", "maxPrice"));
        toolArgs.put("getStorePromotion", Set.of("storeId"));
        toolArgs.put("searchMenu", Set.of("keyword", "maxPrice", "spicy"));
        toolArgs.put("recommendCombo", Set.of("people", "budget", "spicy", "keyword"));
        toolArgs.put("searchPolicy", Set.of("query", "topK"));
        TOOL_ARGS = java.util.Collections.unmodifiableMap(toolArgs);
    }

    private static final int MAX_KEYWORD_LENGTH = 60;

    private final WorkflowProperties properties;

    public WorkflowToolGuard(WorkflowProperties properties) {
        this.properties = properties;
    }

    public boolean isEnforce() {
        return MODE_ENFORCE.equalsIgnoreCase(properties.getToolGuardMode());
    }

    public String mode() {
        return isEnforce() ? MODE_ENFORCE : MODE_AUDIT;
    }

    /** 返回某角色白名单工具的副本；未知角色返回空集合。 */
    public Set<String> toolsForRole(String role) {
        if (role == null) {
            return Set.of();
        }
        Set<String> allowed = ROLE_TOOLS.get(role.trim().toUpperCase(Locale.ROOT));
        return allowed == null ? Set.of() : new LinkedHashSet<>(allowed);
    }

    @Getter
    public static class Decision {
        private final boolean allowed;
        private final String reason;

        public Decision(boolean allowed, String reason) {
            this.allowed = allowed;
            this.reason = reason;
        }
    }

    /**
     * 计算一次工具调用是否被允许（纯判断，不抛异常、不关闭执行，测试和审计都用它）。
     */
    public Decision evaluate(String role, String toolName, Long userId, Long storeId,
                             Map<String, Object> args) {
        if (role == null || role.trim().isEmpty()) {
            // 非工作流调用：单 Agent / 普通聊天保持原有行为。
            return new Decision(true, "legacy-no-role");
        }
        String normalizedRole = role.trim().toUpperCase(Locale.ROOT);
        Set<String> allowedTools = ROLE_TOOLS.get(normalizedRole);
        if (allowedTools == null) {
            return deny("未知工作流角色: " + role);
        }
        if (toolName == null || toolName.trim().isEmpty()) {
            return deny("工具名称为空");
        }
        String tool = toolName.trim();
        if (!allowedTools.contains(tool)) {
            return deny("角色 " + normalizedRole + " 无权调用工具 " + tool);
        }
        if (userId == null || userId <= 0) {
            return deny("缺少有效 userId 上下文");
        }
        if (storeId != null && storeId <= 0) {
            return deny("非法 storeId 上下文");
        }
        Map<String, Object> safeArgs = args == null ? Map.of() : args;

        Set<String> allowedArgs = TOOL_ARGS.get(tool);
        if (allowedArgs == null) {
            return deny("工具未登记参数白名单: " + tool);
        }
        for (String key : safeArgs.keySet()) {
            if (!allowedArgs.contains(key)) {
                return deny("工具 " + tool + " 不接受参数: " + key);
            }
        }

        Object argUserId = safeArgs.get("userId");
        if (argUserId != null) {
            Long parsed = toLong(argUserId);
            if (parsed == null || !parsed.equals(userId)) {
                return deny("userId 参数与当前用户上下文不一致");
            }
        }
        Object argStoreId = safeArgs.get("storeId");
        if (argStoreId != null) {
            Long parsed = toLong(argStoreId);
            if (parsed == null || parsed <= 0) {
                return deny("storeId 参数不合法");
            }
            // 只有在"当前门店上下文明确存在"时才比较跨门店；
            // 工作流入口可能没有选择门店（storeId=null），此时允许工具按显式门店参数查询，不构成越权证据。
            if (storeId != null && !parsed.equals(storeId)) {
                return deny("跨门店工具调用被拒绝: 当前门店 " + storeId + "，参数门店 " + parsed);
            }
        }

        Decision paramDecision = validateParams(tool, safeArgs);
        if (paramDecision != null) {
            return paramDecision;
        }
        return new Decision(true, "ok");
    }

    /**
     * 执行前校验。audit 模式记录日志后放行；enforce 模式抛异常拒绝。
     */
    public void assertAllowed(String role, String toolName, Long userId, Long storeId,
                              Map<String, Object> args) {
        Decision decision = evaluate(role, toolName, userId, storeId, args);
        if (decision.isAllowed()) {
            return;
        }
        log.warn("[ToolGuard][{}] 越权/非法工具调用被拦截: role={} tool={} userId={} storeId={} reason={}",
                mode(), role, toolName, userId, storeId, decision.getReason());
        if (isEnforce()) {
            throw new ToolGuardViolationException(decision.getReason(), role, toolName);
        }
    }

    private Decision validateParams(String tool, Map<String, Object> args) {
        Object keyword = args.get("keyword");
        if (keyword != null) {
            if (!(keyword instanceof String)) {
                return deny("keyword 参数类型不合法");
            }
            if (((String) keyword).length() > MAX_KEYWORD_LENGTH) {
                return deny("keyword 参数超长（最多 " + MAX_KEYWORD_LENGTH + " 字符）");
            }
        }
        Object maxPrice = args.get("maxPrice");
        if (maxPrice != null && toDouble(maxPrice) == null
                || (maxPrice != null && (toDouble(maxPrice) < 0 || toDouble(maxPrice) > 100000))) {
            return deny("maxPrice 参数不合法");
        }
        Object budget = args.get("budget");
        if (budget != null && (toDouble(budget) == null || toDouble(budget) < 0 || toDouble(budget) > 1000000)) {
            return deny("budget 参数不合法");
        }
        Object people = args.get("people");
        if (people != null) {
            Long p = toLong(people);
            if (p == null || p <= 0 || p > 50) {
                return deny("people 参数不合法（范围 1-50）");
            }
        }
        Object spicy = args.get("spicy");
        if (spicy != null && !(spicy instanceof Boolean)) {
            return deny("spicy 参数类型不合法（应为布尔值）");
        }
        if ("searchMenu".equals(tool) || "getStoreMenu".equals(tool)) {
            if (args.containsKey("storeId") && args.get("storeId") == null) {
                return deny("storeId 参数为空");
            }
        }
        return null;
    }

    private Decision deny(String reason) {
        return new Decision(false, reason);
    }

    private static Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    public static class ToolGuardViolationException extends RuntimeException {
        private final String role;
        private final String toolName;

        public ToolGuardViolationException(String message, String role, String toolName) {
            super(message);
            this.role = role;
            this.toolName = toolName;
        }

        public String getRole() {
            return role;
        }

        public String getToolName() {
            return toolName;
        }
    }
}
