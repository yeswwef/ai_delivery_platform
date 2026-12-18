package com.sky.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.agent.entity.AgentCollabRun;
import com.sky.agent.mapper.AgentCollabMapper;
import com.sky.ai.LlmClient;
import com.sky.ai.agent.SpringAiAgent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * P4.4 多智能体协作：
 * 调度器（Supervisor）拆任务 -> 专家（Specialist）各自带角色 prompt + 工具 -> 汇总器（Reviewer）出结论。
 * 写操作仍然只给建议，不直接执行。
 */
@Service
public class MultiAgentService {

    @Autowired
    private AgentCollabMapper mapper;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private SpringAiAgent springAiAgent;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 专家并行执行；每个专家独立会话 id，避免 ChatMemory 并发写同一会话。 */
    private final ExecutorService specialistPool = Executors.newFixedThreadPool(3);

    public Map<String, Object> collab(Long userId, String message) {
        return collab(userId, com.sky.context.BaseContext.getStoreId(), message);
    }

    public Map<String, Object> collab(Long userId, Long storeId, String message) {
        if (message == null || message.trim().isEmpty()) {
            throw new IllegalArgumentException("请告诉多智能体要分析什么");
        }
        if (!llmClient.enabled()) {
            throw new IllegalStateException("模型未启用，多智能体协作需要 DEEPSEEK_API_KEY");
        }

        AgentCollabRun run = AgentCollabRun.builder()
                .userId(userId).message(message).status("RUNNING").build();
        mapper.insert(run);

        String planText = llmClient.chat(plannerPrompt(), message);
        List<String> roles = parseRoles(planText, message);

        List<Map<String, Object>> trace = new ArrayList<>();
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            final String role = roles.get(i);
            final int index = i;
            futures.add(CompletableFuture.supplyAsync(() -> {
                SpringAiAgent.Result result = springAiAgent.runWithPrompt(
                        userId, storeId, 9000000L + run.getId() * 10 + index, specialistPrompt(role),
                        "用户任务：" + message + "\n调度计划：" + planText);
                String answer = result == null || result.getAnswer() == null ? "专家未返回结果" : result.getAnswer();
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("role", role);
                item.put("roleName", roleName(role));
                item.put("answer", answer);
                item.put("tools", result == null ? "" : String.valueOf(result.getTraces()));
                return item;
            }, specialistPool));
        }
        StringBuilder transcript = new StringBuilder();
        for (CompletableFuture<Map<String, Object>> future : futures) {
            try {
                Map<String, Object> item = future.get(25, TimeUnit.SECONDS);
                trace.add(item);
                transcript.append("【").append(item.get("roleName")).append("】\n")
                        .append(item.get("answer")).append("\n\n");
            } catch (Exception e) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("role", "UNKNOWN");
                item.put("roleName", "专家超时");
                item.put("answer", "该专家未在时限内返回");
                trace.add(item);
                transcript.append("【专家超时】该专家未在时限内返回\n\n");
            }
        }

        String finalAnswer = llmClient.chat(composerPrompt(), "用户问题：" + message + "\n\n专家意见：\n" + transcript);
        finalAnswer = compactAnswer(finalAnswer);
        if (finalAnswer == null || finalAnswer.trim().isEmpty()) {
            finalAnswer = compactAnswer(trace.isEmpty() ? "" : String.valueOf(trace.get(0).get("answer")));
        }

        run.setPlanJson(write(planText));
        run.setTraceJson(write(trace));
        run.setResult(finalAnswer);
        run.setStatus("SUCCEEDED");
        mapper.update(run);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", run.getId());
        out.put("plan", planText);
        out.put("agents", trace);
        out.put("result", finalAnswer);
        return out;
    }

    public List<AgentCollabRun> list(Long userId) {
        return mapper.list(userId);
    }

    @PreDestroy
    public void shutdown() {
        specialistPool.shutdownNow();
    }

    private List<String> parseRoles(String plan, String message) {
        Set<String> roles = new LinkedHashSet<>();
        String text = plan == null ? "" : plan.toUpperCase();
        for (String role : Arrays.asList("ORDER", "REFUND", "MENU", "URGE")) {
            if (text.contains(role)) {
                roles.add(role);
            }
        }
        if (roles.isEmpty()) {
            roles.add(fallbackRole(message));
        }
        List<String> out = new ArrayList<>(roles);
        return out.size() > 3 ? out.subList(0, 3) : out;
    }

    private String fallbackRole(String message) {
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

    private String plannerPrompt() {
        return "你是多智能体调度器。把用户任务拆给下列专家，最多 3 个："
                + "ORDER（订单/购物车/取消/下单事实）、REFUND（退款/售后规则）、"
                + "MENU（菜单/配餐/推荐）、URGE（催单/履约）。"
                + "只输出 JSON，格式：{\"agents\":[\"ORDER\",\"REFUND\"]}，不要解释。";
    }

    /**
     * 全新回答 Agent：不参与分析，只负责把专家结论改写成用户能一眼看懂的短回答。
     */
    private String composerPrompt() {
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
    private String compactAnswer(String text) {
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

    private String specialistPrompt(String role) {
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
        return "你是订单专家。负责订单状态、订单明细、购物车、取消条件。"
                + "状态码：1待付款、2待接单、3已接单、4派送中、5已完成、6已取消；"
                + "payStatus：0未支付、1已支付、2已退款。"
                + "必须调用订单/购物车工具，不要编造；不要直接执行写操作。";
    }

    private String roleName(String role) {
        switch (role) {
            case "REFUND":
                return "售后专家";
            case "MENU":
                return "菜单专家";
            case "URGE":
                return "履约专家";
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
