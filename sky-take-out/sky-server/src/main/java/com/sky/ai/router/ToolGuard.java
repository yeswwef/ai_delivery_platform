package com.sky.ai.router;

import com.sky.context.BaseContext;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Tool 路由的统一闸门：白名单、上下文、参数与超时。
 * 只允许读工具；写操作由确定性接口和确认卡负责。
 */
@Component
public class ToolGuard {

    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final long DEFAULT_TIMEOUT_MS = 20_000L;

    private static final Set<String> ALLOWED_INTENTS = Set.of(
            "MENU", "STORE", "STORE_INFO", "STORE_ATTRIBUTION", "STORE_DETAIL", "STORE_LIST", "STORE_SWITCH", "PROMOTION",
            "ORDER", "ORDER_STATUS", "ORDER_DETAIL", "CART", "ADD_ITEM", "COMBO", "PLACE_ORDER"
    );

    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    public void check(ChatContext context, RouteDecision decision) {
        if (context == null || context.getUserId() == null) {
            throw new ToolGuardException("missing user context");
        }
        if (context.getStoreId() == null) {
            throw new ToolGuardException("missing store context");
        }
        String message = context.getMessage() == null ? "" : context.getMessage();
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new ToolGuardException("message too long");
        }
        String intent = decision == null || decision.getIntent() == null
                ? "" : decision.getIntent().toUpperCase();
        if (!ALLOWED_INTENTS.contains(intent)) {
            throw new ToolGuardException("intent not allowed for tool route: " + intent);
        }
    }

    public <T> T call(ChatContext context, Callable<T> task) {
        return call(context, DEFAULT_TIMEOUT_MS, task);
    }

    public <T> T call(long timeoutMs, Callable<T> task) {
        return call(null, timeoutMs, task);
    }

    public <T> T call(ChatContext context, long timeoutMs, Callable<T> task) {
        Long currentId = BaseContext.getCurrentId();
        Long merchantId = BaseContext.getMerchantId();
        Long storeId = BaseContext.getStoreId();
        String role = BaseContext.getRole();
        String dataScope = BaseContext.getDataScope();
        Callable<T> wrapped = () -> {
            try {
                if (context != null && context.getUserId() != null) {
                    BaseContext.setCurrentId(context.getUserId());
                } else if (currentId != null) {
                    BaseContext.setCurrentId(currentId);
                }
                if (merchantId != null) BaseContext.setMerchantId(merchantId);
                if (context != null && context.getStoreId() != null) {
                    BaseContext.setStoreId(context.getStoreId());
                } else if (storeId != null) {
                    BaseContext.setStoreId(storeId);
                }
                if (role != null) BaseContext.setRole(role);
                if (dataScope != null) BaseContext.setDataScope(dataScope);
                return task.call();
            } finally {
                BaseContext.clear();
            }
        };
        Future<T> future = executor.submit(wrapped);
        try {
            return future.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ToolGuardException("tool timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolGuardException("tool interrupted");
        } catch (Exception e) {
            throw new ToolGuardException("tool failed: " + e.getMessage());
        }
    }

    public Map<String, Object> denial(String reason) {
        return Map.of("toolGuard", false, "reason", reason == null ? "denied" : reason);
    }
}
