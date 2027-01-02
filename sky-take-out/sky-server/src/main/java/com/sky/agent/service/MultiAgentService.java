package com.sky.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.mapper.AgentCollabMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.agent.SpringAiAgent;
import com.sky.ai.router.DomainExtractor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * P4.4 多智能体协作：
 * 调度器（Supervisor）拆任务 -> 专家（Specialist）各自带角色 prompt + 工具 -> 汇总器（Reviewer）出结论。
 * 写操作仍然只给建议，不直接执行。
 */
@Slf4j
@Service
public class MultiAgentService {

    @Autowired
    private AgentCollabMapper mapper;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private SpringAiAgent springAiAgent;

    @Value("${sky.ai.multi-agent.max-attempts:2}")
    private int specialistMaxAttempts = 2;

    @Value("${sky.ai.multi-agent.specialist-timeout-ms:30000}")
    private long specialistTimeoutMs = 30000L;

    /** 单专家重试间隔（毫秒）。 */
    private static final long RETRY_BACKOFF_MS = 100L;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 专家并行执行；每个专家独立会话 id，避免 ChatMemory 并发写同一会话。 */
    private final ExecutorService specialistPool = Executors.newFixedThreadPool(3);

    public Map<String, Object> collab(Long userId, String message) {
        return collab(userId, com.sky.context.BaseContext.getStoreId(), message);
    }

    public Map<String, Object> collab(Long userId, Long storeId, String message) {
        return collab(userId, storeId, message, Collections.emptyList());
    }

    public Map<String, Object> collab(Long userId, Long storeId, String message, List<String> domains) {
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("请告诉多智能体要分析什么");
        }
        if (!llmClient.enabled()) {
            throw new IllegalStateException("模型未启用，多智能体协作需要 DEEPSEEK_API_KEY");
        }

        AgentCollabRun run = createRun(userId, message);

        String planResult = llmClient.chat(plannerPrompt(), message);
        final String planText = planResult == null ? "" : planResult;
        List<String> requiredRoles = DomainExtractor.requiredRoles(domains);
        List<String> roles = parseRoles(planText, message, requiredRoles);
        int maxAttempts = getSpecialistMaxAttempts();
        List<Map<String, Object>> trace = runParallelSpecialists(
                userId, storeId, run.getId() == null ? 0L : run.getId(), roles, message, planText);

        StringBuilder transcript = new StringBuilder();
        int successCount = 0;
        int failedCount = 0;
        Map<String, Object> firstSuccess = null;
        for (Map<String, Object> item : trace) {
            if ("SUCCESS".equals(item.get("status"))) {
                successCount++;
                if (firstSuccess == null) {
                    firstSuccess = item;
                }
                transcript.append("【").append(item.get("roleName")).append("】\n")
                        .append(item.get("answer")).append("\n\n");
            } else {
                failedCount++;
                transcript.append("【").append(item.get("roleName")).append("】暂无结果\n\n");
            }
        }

        boolean composerFailed = false;
        String finalAnswer = "";
        if (successCount > 0 && firstSuccess != null) {
            try {
                finalAnswer = compactAnswer(llmClient.chat(
                        composerPrompt(), "用户问题：" + message + "\n\n专家意见：\n" + transcript));
            } catch (Exception e) {
                composerFailed = true;
                log.warn("multi agent composer failed: {}", e.getMessage());
            }
            if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
                composerFailed = true;
                finalAnswer = compactAnswer(String.valueOf(firstSuccess.get("answer")));
            }
        }
        if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
            composerFailed = true;
            finalAnswer = "暂时无法完成多专家分析，请稍后重试或转人工。";
        }
        boolean degraded = successCount == 0 || failedCount > 0 || composerFailed;

        finishRun(run, planText, trace, finalAnswer, degraded ? "DEGRADED" : "SUCCEEDED");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", run.getId());
        out.put("plan", planText);
        out.put("agents", trace);
        out.put("result", finalAnswer);
        out.put("status", run.getStatus());
        out.put("degraded", degraded);
        out.put("successCount", successCount);
        out.put("failedCount", failedCount);
        out.put("attempts", maxAttempts);
        out.put("domains", domains == null ? Collections.emptyList() : domains);
        out.put("requiredRoles", requiredRoles);
        return out;
    }

    public AgentCollabRun createRun(Long userId, String message) {
        AgentCollabRun run = AgentCollabRun.builder()
                .userId(userId).message(message).status("RUNNING").build();
        mapper.insert(run);
        return run;
    }

    public void finishRun(AgentCollabRun run, String plan, List<Map<String, Object>> trace,
                          String result, String status) {
        run.setPlanJson(write(plan));
        run.setTraceJson(write(trace));
        run.setResult(result);
        run.setStatus(status);
        mapper.update(run);
    }

    public int getSpecialistMaxAttempts() {
        return Math.max(1, specialistMaxAttempts);
    }

    public List<Map<String, Object>> runParallelSpecialists(Long userId, Long storeId, long runId,
                                                            List<String> roles, String message, String plan) {
        List<Map<String, Object>> trace = new ArrayList<>();
        if (roles == null || roles.isEmpty()) {
            return trace;
        }
        int maxAttempts = getSpecialistMaxAttempts();
        long totalTimeoutMs = Math.max(100L, specialistTimeoutMs);
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            final String role = roles.get(i);
            final int index = i;
            futures.add(CompletableFuture.supplyAsync(
                    () -> runSpecialist(userId, storeId, runId, index, role, message, plan, maxAttempts),
                    specialistPool));
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMs);
        for (int i = 0; i < futures.size(); i++) {
            String role = roles.get(i);
            CompletableFuture<Map<String, Object>> future = futures.get(i);
            Map<String, Object> item;
            try {
                long remaining = deadline - System.nanoTime();
                if (remaining > 0) {
                    item = future.get(remaining, TimeUnit.NANOSECONDS);
                } else if (future.isDone()) {
                    item = future.get();
                } else {
                    future.cancel(true);
                    item = specialistFailure(role, "TIMEOUT", 0, "超过专家总时限");
                }
            } catch (TimeoutException e) {
                future.cancel(true);
                item = specialistFailure(role, "TIMEOUT", 0, "超过专家总时限");
            } catch (Exception e) {
                future.cancel(true);
                Throwable cause = e.getCause() == null ? e : e.getCause();
                log.warn("multi agent specialist {} failed: {}", role, cause.getMessage());
                item = specialistFailure(role, "FAILED", 0,
                        cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
            }
            trace.add(item);
        }
        return trace;
    }

    private Map<String, Object> runSpecialist(Long userId, Long storeId, long runId,
                                              int index, String role, String message, String plan,
                                              int maxAttempts) {
        String lastError = "";
        String prompt = "用户任务：" + message + "\n调度计划：" + plan;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                SpringAiAgent.Result result = springAiAgent.runWithPromptForRole(
                        userId, storeId, 9000000L + runId * 100L + index * 10L + attempt,
                        role, specialistPrompt(role), prompt);
                String answer = result == null || result.getAnswer() == null ? "" : result.getAnswer().trim();
                if (!answer.isEmpty() && !"专家未返回结果".equals(answer)) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("role", role);
                    item.put("roleName", roleName(role));
                    item.put("answer", answer);
                    item.put("tools", String.valueOf(result.getTraces()));
                    item.put("status", "SUCCESS");
                    item.put("attempts", attempt);
                    item.put("error", "");
                    return item;
                }
                lastError = "专家返回为空";
            } catch (Exception e) {
                lastError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                log.warn("multi agent role={} attempt={} failed: {}", role, attempt, lastError);
            }
            if (attempt < maxAttempts) {
                try {
                    Thread.sleep(RETRY_BACKOFF_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return specialistFailure(role, "FAILED", maxAttempts, lastError);
    }

    public Map<String, Object> specialistFailure(String role, String status, int attempts, String error) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("role", role);
        item.put("roleName", roleName(role));
        item.put("answer", "暂无结果");
        item.put("tools", "");
        item.put("status", status);
        item.put("attempts", attempts);
        item.put("error", error == null ? "" : error);
        return item;
    }

    public List<AgentCollabRun> list(Long userId) {
        return mapper.list(userId);
    }

    @PreDestroy
    public void shutdown() {
        specialistPool.shutdownNow();
    }

    public List<String> parseRoles(String plan, String message) {
        return parseRoles(plan, message, Collections.emptyList());
    }

    public List<String> parseRoles(String plan, String message, List<String> requiredRoles) {
        Set<String> roles = new LinkedHashSet<>();
        String text = plan == null ? "" : plan.toUpperCase();
        for (String role : Arrays.asList("ORDER", "REFUND", "MENU", "URGE", "STORE", "KNOWLEDGE")) {
            if (text.contains(role)) {
                roles.add(role);
            }
        }
        if (requiredRoles != null) {
            for (String role : requiredRoles) {
                if (role != null && !role.trim().isEmpty()) {
                    roles.add(role.trim().toUpperCase());
                }
            }
        }
        if (roles.isEmpty()) {
            roles.add(fallbackRole(message));
        }
        List<String> out = new ArrayList<>(roles);
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    private String fallbackRole(String message) {
        if (message.contains("门店") && message.contains("地址")) {
            return "STORE";
        }
        if ((message.contains("券") || message.contains("发票") || message.contains("规则"))
                && !message.contains("退款")) {
            return "KNOWLEDGE";
        }
        if (message.contains("退款") || message.contains("售后")) {
            return "REFUND";
        }
        if (message.contains("菜") || message.contains("推荐")) {
            return "MENU";
        }
        if (message.contains("催")) {
            return "URGE";
        }
        return "ORDER";
    }

    public String plannerPrompt() {
        return "你是多智能体调度器。把用户任务拆给下列专家，必须覆盖全部业务领域，最多 4 个："
                + "ORDER（订单/购物车/取消/下单事实）、REFUND（退款/售后规则）、"
                + "MENU（菜单/配餐/推荐）、URGE（催单/履约）、STORE（门店列表/地址/营业时间/配送费/起送/切换）、"
                + "KNOWLEDGE（政策/FAQ/券规则/发票/引用知识库）。"
                + "只输出 JSON，格式：{\"agents\":[\"ORDER\",\"KNOWLEDGE\"]}，不要解释。";
    }

    /**
     * 全新回答 Agent：不参与分析，只负责把专家结论改写成用户能一眼看懂的短回答。
     */
    public String composerPrompt() {
        return "你是真香外卖的客服，不是分析师。根据专家意见，生成给用户看的最终回答。"
                + "硬性要求：1) 只保留结论 + 一个行动建议；2) 1-3 句话，总字数不超过 120 字；"
                + "3) 不要出现专家名称、依据、订单号、状态码、分析过程、Markdown 标题；"
                + "4) 不要声称已经替用户执行取消/退款；5) 如果无需操作，直接说“不用操作”；"
                + "6) 如果专家意见冲突，以 ORDER 专家给出的订单事实为准；无法确认就不下结论，建议转人工。"
                + "只输出最终回答正文。";
    }

    /**
     * 兜底压缩：模型跑偏时，仍保证返回一句结论，而不是整段分析。
     */
    public String compactAnswer(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replace("**", "").replace("【", "").replace("】", "").trim();
        int evidence = s.indexOf("依据");
        if (evidence > 0) {
            s = s.substring(0, evidence);
        }
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > 160) {
            int end = s.lastIndexOf('。', 160);
            s = end > 40 ? s.substring(0, end + 1) : s.substring(0, 160) + "。";
        }
        return s;
    }

    public String specialistPrompt(String role) {
        if ("REFUND".equals(role)) {
            return "你是售后专家。负责退款规则、退款时效、团购券退款、售后边界。"
                    + "可以查订单事实，但不要执行退款，只给判断和建议。";
        }
        if ("MENU".equals(role)) {
            return "你是菜单专家。负责菜品、配餐、预算、口味、不辣筛选。"
                    + "必须调用菜单工具拿真实菜品和价格，不要编造。";
        }
        if ("URGE".equals(role)) {
            return "你是履约专家。负责催单、配送时效、订单状态解释。"
                    + "只陈述事实和建议，不直接执行催单。";
        }
        if ("STORE".equals(role)) {
            return "你是门店专家。负责门店列表、门店信息、地址电话、营业时间、配送费起送价，"
                    + "必须调用 findStores/getStoreInfo 等门店工具，不要编造。";
        }
        if ("KNOWLEDGE".equals(role)) {
            return "你是知识与政策专家。负责退款规则、优惠券规则、发票、售后政策和 FAQ，"
                    + "必须调用 searchPolicy 查知识库并引用依据，不要编造。";
        }
        return "你是订单专家。负责订单状态、订单明细、购物车、取消条件。"
                + "状态码：1待付款、2待接单、3已接单、4派送中、5已完成、6已取消；"
                + "payStatus：0未支付、1已支付、2已退款。"
                + "必须调用订单/购物车工具，不要编造；不要直接执行写操作。";
    }

    public String roleName(String role) {
        switch (role) {
            case "REFUND":
                return "售后专家";
            case "MENU":
                return "菜单专家";
            case "URGE":
                return "履约专家";
            case "STORE":
                return "门店专家";
            case "KNOWLEDGE":
                return "知识与政策专家";
            default:
                return "订单专家";
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }
}
