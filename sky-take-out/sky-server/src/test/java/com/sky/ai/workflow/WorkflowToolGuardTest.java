package com.sky.ai.workflow;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 2：工具白名单与权限守卫测试。
 */
class WorkflowToolGuardTest {

    private WorkflowToolGuard guard(String mode) {
        WorkflowProperties properties = new WorkflowProperties();
        properties.setToolGuardMode(mode);
        return new WorkflowToolGuard(properties);
    }

    @Test
    void whitelistedRoleToolIsAllowed() {
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "order", "getLatestOrder", 5L, 1L, Map.of());
        assertTrue(decision.isAllowed());
    }

    @Test
    void roleCannotCallToolOutsideWhitelist() {
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "ORDER", "searchMenu", 5L, 1L, Map.of("keyword", "牛蛙"));
        assertFalse(decision.isAllowed());
        assertTrue(decision.getReason().contains("无权调用工具"));
    }

    @Test
    void crossStoreToolCallIsRejected() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", 2L);
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "MENU", "getStoreMenu", 5L, 1L, args);
        assertFalse(decision.isAllowed());
        assertTrue(decision.getReason().contains("跨门店"));
    }

    @Test
    void explicitStoreIsAllowedWhenContextHasNoStore() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", 2L);
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "MENU", "getStoreInfo", 5L, null, args);
        assertTrue(decision.isAllowed());
    }

    @Test
    void unknownParameterIsRejected() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("keyword", "牛蛙");
        args.put("sql", "select * from orders");
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "MENU", "searchMenu", 5L, 1L, args);
        assertFalse(decision.isAllowed());
        assertTrue(decision.getReason().contains("不接受参数"));
    }

    @Test
    void overlongKeywordIsRejected() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("keyword", "牛".repeat(61));
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                "MENU", "searchMenu", 5L, 1L, args);
        assertFalse(decision.isAllowed());
        assertTrue(decision.getReason().contains("超长"));
    }

    @Test
    void auditModeLogsButDoesNotThrow() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("storeId", 2L);
        WorkflowToolGuard g = guard("audit");
        assertDoesNotThrow(() -> g.assertAllowed("MENU", "getStoreMenu", 5L, 1L, args));
        assertFalse(g.evaluate("MENU", "getStoreMenu", 5L, 1L, args).isAllowed());
    }

    @Test
    void enforceModeThrowsOnViolation() {
        WorkflowToolGuard g = guard("enforce");
        WorkflowToolGuard.ToolGuardViolationException ex = assertThrows(
                WorkflowToolGuard.ToolGuardViolationException.class,
                () -> g.assertAllowed("ORDER", "searchMenu", 5L, 1L, Map.of()));
        assertEquals("ORDER", ex.getRole());
        assertEquals("searchMenu", ex.getToolName());
    }

    @Test
    void legacyCallWithoutRoleIsAllowed() {
        WorkflowToolGuard.Decision decision = guard("enforce").evaluate(
                null, "searchMenu", 0L, null, Map.of());
        assertTrue(decision.isAllowed());
        assertEquals("legacy-no-role", decision.getReason());
    }

    @Test
    void roleWhitelistCoversAllFourRoles() {
        WorkflowToolGuard g = guard("enforce");
        assertTrue(g.toolsForRole("ORDER").containsAll(java.util.Set.of("getLatestOrder", "getCart", "findStores")));
        assertTrue(g.toolsForRole("REFUND").containsAll(java.util.Set.of("getLatestOrder", "searchMenu")));
        assertTrue(g.toolsForRole("MENU").contains("recommendCombo"));
        assertTrue(g.toolsForRole("URGE").contains("getStoreInfo"));
        assertTrue(g.toolsForRole("STORE").contains("findStores"));
        assertTrue(g.toolsForRole("STORE").contains("getStoreInfo"));
        assertTrue(g.toolsForRole("KNOWLEDGE").contains("searchPolicy"));
        assertTrue(g.toolsForRole("UNKNOWN").isEmpty());
    }
}
