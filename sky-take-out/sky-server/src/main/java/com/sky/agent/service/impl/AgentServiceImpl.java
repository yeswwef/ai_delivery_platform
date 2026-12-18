package com.sky.agent.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.agent.entity.AgentApproval;
import com.sky.agent.entity.AgentEvent;
import com.sky.agent.entity.AgentRefundRequest;
import com.sky.agent.entity.AgentRun;
import com.sky.agent.entity.AgentStep;
import com.sky.agent.mapper.AgentRunMapper;
import com.sky.agent.service.AgentActionService;
import com.sky.agent.service.AgentService;
import com.sky.agent.service.AgentSpecialist;
import com.sky.entity.Orders;
import com.sky.service.AiService;
import com.sky.service.GroupService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AgentServiceImpl implements AgentService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final Pattern ID_PATTERN = Pattern.compile("(\\d{6,20})");
    private static final Pattern EXPLICIT_ORDER_PATTERN = Pattern.compile("(?:订单|单号|#)\\s*(\\d{1,20})");

    @Autowired
    private AgentRunMapper mapper;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AiService aiService;
    @Autowired
    private GroupService groupService;
    @Autowired
    private AgentActionService actionService;

    @Override
    @Transactional
    public AgentRun create(Long userId, String message) {
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("请告诉我要做什么，例如：取消最近一笔订单");
        }

        String intent;
        String tool;
        String risk;
        if (text.contains("退款")) {
            intent = "REFUND"; tool = "refund"; risk = "HIGH";
        } else if (text.contains("下单")) {
            intent = "CREATE_ORDER"; tool = "createOrder"; risk = "HIGH";
        } else if (text.contains("取消")) {
            intent = "CANCEL_ORDER"; tool = "cancelOrder"; risk = "HIGH";
        } else if (text.contains("催")) {
            intent = "URGE_ORDER"; tool = "urgeOrder"; risk = "LOW";
        } else if (text.contains("地址")) {
            intent = "UPDATE_ADDRESS"; tool = "updateAddress"; risk = "HIGH";
        } else {
            throw new IllegalArgumentException("目前支持：取消订单、催单、申请退款、下单");
        }

        List<Orders> candidates = mapper.listRecentOrders(userId, 5);
        Orders selected = resolveExplicitOrder(userId, text, candidates);

        Map<String, Object> context = new LinkedHashMap<>();
        context.put("specialist", AgentSpecialist.of(intent));
        context.put("candidates", summaries(candidates));
        context.put("selectedOrderId", selected == null ? null : selected.getId());

        if ("CREATE_ORDER".equals(intent)) {
            Map<String, Object> preview = aiService.previewOrder(userId);
            if (preview == null) {
                throw new IllegalStateException("购物车是空的，先加购再下单");
            }
            if (preview.get("error") != null) {
                throw new IllegalStateException(String.valueOf(preview.get("error")));
            }
            context.put("cart", preview);
        } else {
            if (candidates.isEmpty()) {
                throw new IllegalStateException("没有找到可操作的订单");
            }
            if (selected == null && candidates.size() == 1) {
                selected = candidates.get(0);
                context.put("selectedOrderId", selected.getId());
            }
        }

        boolean needSelect = selected == null && !"CREATE_ORDER".equals(intent);
        String title = title(intent, selected == null ? null : selected.getNumber());
        String status = needSelect ? "WAITING_CONFIRM" : "WAITING_APPROVAL";

        AgentRun run = AgentRun.builder()
                .runNo("AR" + LocalDateTime.now().format(NO_FORMAT))
                .userId(userId)
                .title(title)
                .intent(intent)
                .status(status)
                .riskLevel(risk)
                .planJson("[]")
                .contextJson(write(context))
                .approvalRequired(1)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        mapper.insertRun(run);

        List<PlanStep> plan = plan(intent, selected);
        List<Map<String, Object>> planJson = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            PlanStep p = plan.get(i);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("step", i + 1);
            item.put("tool", p.tool);
            item.put("title", p.title);
            item.put("args", p.args);
            planJson.add(item);

            mapper.insertStep(AgentStep.builder()
                    .runId(run.getId())
                    .stepNo(i + 1)
                    .toolName(p.tool)
                    .title(p.title)
                    .argsJson(write(p.args))
                    .status("PENDING")
                    .build());
        }
        run.setPlanJson(write(planJson));
        mapper.updateRun(run);
        event(run.getId(), "RUN_CREATED", needSelect ? "任务已创建，请先确认操作对象" : "任务已创建，等待确认执行");
        return run;
    }

    @Override
    @Transactional
    public Map<String, Object> selectOrder(Long userId, Long id, Long orderId) {
        AgentRun run = ownRun(userId, id);
        if (!"WAITING_CONFIRM".equals(run.getStatus())) {
            throw new IllegalStateException("当前任务不需要选择订单");
        }
        Orders order = mapper.findUserOrder(orderId, userId);
        if (order == null) {
            throw new IllegalArgumentException("订单不存在或不属于当前用户");
        }
        Map<String, Object> context = read(run.getContextJson());
        context.put("selectedOrderId", order.getId());
        context.put("selectedOrder", summary(order));
        run.setContextJson(write(context));
        run.setStatus("WAITING_APPROVAL");
        run.setUpdatedAt(LocalDateTime.now());
        mapper.updateRun(run);
        event(id, "ORDER_SELECTED", "已选择订单 " + order.getNumber());
        return detail(userId, id);
    }

    @Override
    public List<AgentRun> list(Long userId) {
        return mapper.listRuns(userId);
    }

    @Override
    public Map<String, Object> detail(Long userId, Long id) {
        AgentRun run = ownRun(userId, id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", run);
        result.put("context", read(run.getContextJson()));
        result.put("steps", mapper.listSteps(id));
        result.put("approvals", mapper.listApprovals(id));
        result.put("events", mapper.listEvents(id));
        result.put("actions", actionService.listByRun(id));
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> approve(Long userId, Long id, String approverName, String comment) {
        AgentRun run = ownRun(userId, id);
        if ("WAITING_CONFIRM".equals(run.getStatus())) {
            throw new IllegalStateException("请先选择要操作的订单");
        }
        if (!"WAITING_APPROVAL".equals(run.getStatus())) {
            throw new IllegalStateException("当前任务不在待确认状态");
        }
        return doApprove(run, userId, userId, approverName, comment);
    }

    private Map<String, Object> doApprove(AgentRun run, Long userId, Long approverId, String approverName, String comment) {
        Long id = run.getId();
        mapper.insertApproval(AgentApproval.builder()
                .runId(id).approverId(approverId).approverName(approverName)
                .decision("APPROVE").comment(comment).createdAt(LocalDateTime.now()).build());
        run.setStatus("EXECUTING");
        run.setUpdatedAt(LocalDateTime.now());
        mapper.updateRun(run);
        event(id, "APPROVED", approverName + " 已确认执行");

        Map<String, Object> context = read(run.getContextJson());
        List<AgentStep> steps = mapper.listSteps(id);
        boolean ok = true;
        String summary = null;
        for (AgentStep step : steps) {
            step.setStatus("RUNNING");
            step.setStartedAt(LocalDateTime.now());
            mapper.updateStep(step);
            try {
                Map<String, Object> result = actionService.executeOnce(run.getId(), step.getStepNo(), step.getToolName(), userId, () -> execute(userId, run, step, context));
                step.setStatus("SUCCEEDED");
                step.setResultJson(write(result));
                step.setFinishedAt(LocalDateTime.now());
                mapper.updateStep(step);
                summary = String.valueOf(result.getOrDefault("message", step.getTitle() + " 完成"));
                event(id, "STEP_SUCCEEDED", step.getTitle() + "：" + summary);
            } catch (Exception e) {
                ok = false;
                step.setStatus("FAILED");
                step.setErrorMessage(e.getMessage());
                step.setFinishedAt(LocalDateTime.now());
                mapper.updateStep(step);
                summary = e.getMessage();
                event(id, "STEP_FAILED", step.getTitle() + " 失败：" + e.getMessage());
                break;
            }
        }
        run.setContextJson(write(context));
        run.setStatus(ok ? "SUCCEEDED" : "FAILED");
        run.setResultSummary(summary == null ? "已执行" : summary);
        run.setFinishedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
        mapper.updateRun(run);
        event(id, ok ? "RUN_SUCCEEDED" : "RUN_FAILED", summary == null ? "执行完成" : summary);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", run);
        result.put("context", context);
        result.put("steps", mapper.listSteps(id));
        return result;
    }

    @Override
    public List<Map<String, Object>> listApprovalRuns(String status) {
        String mapped = status == null ? "" : status.trim().toUpperCase();
        if (mapped.isEmpty() || "PENDING".equals(mapped) || "WAITING".equals(mapped)) {
            mapped = "WAITING_APPROVAL";
        }
        List<AgentRun> runs = mapper.listRunsByStatus(mapped);
        List<Map<String, Object>> result = new ArrayList<>();
        for (AgentRun run : runs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("run", run);
            item.put("context", read(run.getContextJson()));
            item.put("steps", mapper.listSteps(run.getId()));
            item.put("approvals", mapper.listApprovals(run.getId()));
            result.add(item);
        }
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> approveByAdmin(Long id, Long approverId, String approverName, String comment) {
        AgentRun run = requireApprovalRun(id);
        return doApprove(run, run.getUserId(), approverId, approverName, comment);
    }

    @Override
    @Transactional
    public Map<String, Object> rejectByAdmin(Long id, Long approverId, String approverName, String comment) {
        AgentRun run = requireApprovalRun(id);
        mapper.insertApproval(AgentApproval.builder()
                .runId(id).approverId(approverId).approverName(approverName)
                .decision("REJECT")
                .comment(comment == null || comment.trim().isEmpty() ? "审批驳回" : comment)
                .createdAt(LocalDateTime.now()).build());
        run.setStatus("REJECTED");
        run.setResultSummary(comment == null || comment.trim().isEmpty() ? "审批驳回" : "审批驳回：" + comment);
        run.setFinishedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
        mapper.updateRun(run);
        event(id, "REJECTED", approverName + " 已驳回审批");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", run);
        result.put("approvals", mapper.listApprovals(id));
        return result;
    }

    private AgentRun requireApprovalRun(Long id) {
        AgentRun run = mapper.getRun(id);
        if (run == null) {
            throw new IllegalStateException("任务不存在");
        }
        if ("WAITING_CONFIRM".equals(run.getStatus())) {
            throw new IllegalStateException("用户尚未选择订单，无法审批");
        }
        if (!"WAITING_APPROVAL".equals(run.getStatus())) {
            throw new IllegalStateException("当前任务不在待审批状态");
        }
        return run;
    }

    private Map<String, Object> execute(Long userId, AgentRun run, AgentStep step, Map<String, Object> ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        Orders order = currentOrder(userId, ctx);
        switch (step.getToolName()) {
            case "resolveOrder":
                if (order == null) {
                    throw new IllegalStateException("没有可操作订单，请选择");
                }
                ctx.put("selectedOrder", summary(order));
                ctx.put("selectedOrderId", order.getId());
                result.put("orderId", order.getId());
                result.put("orderNumber", order.getNumber());
                result.put("status", order.getStatus());
                result.put("payStatus", order.getPayStatus());
                result.put("message", "已锁定订单 " + order.getNumber());
                return result;

            case "validateCancel":
                assertCancelable(order);
                result.put("orderId", order.getId());
                result.put("message", "订单可取消");
                return result;

            case "cancelOrder":
                int rows;
                if (Integer.valueOf(2).equals(order.getBizType())) {
                    if (!Integer.valueOf(0).equals(order.getPayStatus()) || !Integer.valueOf(1).equals(order.getStatus())) {
                        throw new IllegalStateException("团购订单仅支持取消待支付订单");
                    }
                    groupService.cancelOrder(order.getNumber());
                    rows = 1;
                } else if (Integer.valueOf(0).equals(order.getPayStatus())) {
                    rows = mapper.cancelUnpaidOrder(order.getId(), userId, "用户通过 Agent 取消未支付订单");
                } else {
                    rows = mapper.cancelPaidOrder(order.getId(), userId, "用户通过 Agent 取消订单");
                }
                if (rows == 0) {
                    throw new IllegalStateException("订单状态已变化，取消失败");
                }
                result.put("orderId", order.getId());
                result.put("status", 6);
                result.put("message", "订单 " + order.getNumber() + " 已取消");
                return result;

            case "previewCart":
                Map<String, Object> preview = aiService.previewOrder(userId);
                if (preview == null) {
                    throw new IllegalStateException("购物车是空的");
                }
                if (preview.get("error") != null) {
                    throw new IllegalStateException(String.valueOf(preview.get("error")));
                }
                ctx.put("cart", preview);
                result.put("count", preview.get("count"));
                result.put("total", preview.get("total"));
                result.put("addressLine", preview.get("addressLine"));
                result.put("message", "已预览购物车：" + preview.get("count") + " 件，合计 ¥" + preview.get("total"));
                return result;

            case "validateAddress":
                Map<String, Object> cart = asMap(ctx.get("cart"));
                if (cart.get("addressBookId") == null) {
                    throw new IllegalStateException("没有收货地址，请先添加地址");
                }
                result.put("addressBookId", cart.get("addressBookId"));
                result.put("addressLine", cart.get("addressLine"));
                result.put("message", "地址已校验");
                return result;

            case "createOrder":
                Map<String, Object> created = aiService.submitOrder(userId, "Agent 任务创建");
                result.put("orderId", created.get("orderId"));
                result.put("orderNumber", created.get("orderNumber"));
                result.put("amount", created.get("amount"));
                result.put("message", "订单已创建：" + created.get("orderNumber"));
                return result;

            case "validateRefund":
                if (order == null) {
                    throw new IllegalStateException("没有可退款订单");
                }
                if (Integer.valueOf(0).equals(order.getPayStatus())) {
                    throw new IllegalStateException("订单未支付，无需退款");
                }
                if (Integer.valueOf(2).equals(order.getPayStatus())) {
                    throw new IllegalStateException("订单已退款");
                }
                if (Integer.valueOf(6).equals(order.getStatus()) || Integer.valueOf(5).equals(order.getStatus())) {
                    throw new IllegalStateException("已完成或已取消订单请走售后人工");
                }
                ctx.put("refundAmount", order.getAmount());
                result.put("amount", order.getAmount());
                result.put("message", "订单可申请退款");
                return result;

            case "createRefundRequest":
                BigDecimal amount = order.getAmount() == null ? BigDecimal.ZERO : order.getAmount();
                AgentRefundRequest request = AgentRefundRequest.builder()
                        .runId(run.getId())
                        .orderId(order.getId())
                        .userId(userId)
                        .amount(amount)
                        .reason("用户通过 Agent 申请退款")
                        .status("PENDING")
                        .createdAt(LocalDateTime.now())
                        .build();
                mapper.insertRefundRequest(request);
                result.put("refundRequestId", request.getId());
                result.put("status", "PENDING");
                result.put("message", "退款申请已提交，等待商家审核（订单 " + order.getNumber() + "）");
                return result;

            case "recordUrge":
                mapper.insertUrge(run.getId(), order.getId(), userId, "用户通过 Agent 催单");
                result.put("orderId", order.getId());
                result.put("status", "RECORDED");
                result.put("message", "催单已记录并通知商家（订单 " + order.getNumber() + "）");
                return result;

            case "handoffAddress":
                throw new IllegalStateException("地址修改需要人工处理，已记录任务");

            default:
                throw new IllegalStateException("未授权的工具：" + step.getToolName());
        }
    }

    private void assertCancelable(Orders order) {
        if (order == null) {
            throw new IllegalStateException("没有可取消订单");
        }
        if (Integer.valueOf(2).equals(order.getBizType())) {
            if (!Integer.valueOf(0).equals(order.getPayStatus()) || !Integer.valueOf(1).equals(order.getStatus())) {
                throw new IllegalStateException("团购订单仅支持取消待支付订单");
            }
            return;
        }
        if (Integer.valueOf(0).equals(order.getPayStatus()) && Integer.valueOf(1).equals(order.getStatus())) {
            return;
        }
        if (Integer.valueOf(1).equals(order.getPayStatus()) && Integer.valueOf(2).equals(order.getStatus())) {
            return;
        }
        throw new IllegalStateException("订单当前状态不可取消（未支付待付款或已支付待接单才可取消）");
    }

    private Orders resolveExplicitOrder(Long userId, String text, List<Orders> candidates) {
        Orders explicit = matchOrder(userId, text, candidates, EXPLICIT_ORDER_PATTERN);
        if (explicit != null) {
            return explicit;
        }
        return matchOrder(userId, text, candidates, ID_PATTERN);
    }

    private Orders matchOrder(Long userId, String text, List<Orders> candidates, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            String token = matcher.group(1);
            Orders byId = null;
            try {
                byId = mapper.findUserOrder(Long.valueOf(token), userId);
            } catch (Exception ignore) {
                // 不是数据库 id
            }
            if (byId != null) {
                return byId;
            }
            for (Orders o : candidates) {
                if (o.getNumber() != null && o.getNumber().contains(token)) {
                    return o;
                }
            }
        }
        return null;
    }

    private Orders currentOrder(Long userId, Map<String, Object> ctx) {
        Object id = ctx.get("selectedOrderId");
        if (id == null) {
            Object selected = ctx.get("selectedOrder");
            if (selected instanceof Map) {
                id = ((Map<?, ?>) selected).get("id");
            }
        }
        if (id == null) {
            return null;
        }
        return mapper.findUserOrder(Long.valueOf(String.valueOf(id)), userId);
    }

    private List<PlanStep> plan(String intent, Orders selected) {
        List<PlanStep> plan = new ArrayList<>();
        Map<String, Object> empty = new LinkedHashMap<>();
        if (selected != null) {
            empty.put("orderId", selected.getId());
        }
        switch (intent) {
            case "CANCEL_ORDER":
                plan.add(new PlanStep("resolveOrder", "锁定待取消订单", empty));
                plan.add(new PlanStep("validateCancel", "校验订单状态", empty));
                plan.add(new PlanStep("cancelOrder", "取消订单", empty));
                break;
            case "CREATE_ORDER":
                plan.add(new PlanStep("previewCart", "预览购物车", new LinkedHashMap<>()));
                plan.add(new PlanStep("validateAddress", "校验收货地址", new LinkedHashMap<>()));
                plan.add(new PlanStep("createOrder", "创建订单", new LinkedHashMap<>()));
                break;
            case "REFUND":
                plan.add(new PlanStep("resolveOrder", "锁定退款订单", empty));
                plan.add(new PlanStep("validateRefund", "校验退款条件", empty));
                plan.add(new PlanStep("createRefundRequest", "提交退款申请", empty));
                break;
            case "URGE_ORDER":
                plan.add(new PlanStep("resolveOrder", "锁定催单订单", empty));
                plan.add(new PlanStep("recordUrge", "记录催单", empty));
                break;
            default:
                plan.add(new PlanStep("resolveOrder", "锁定订单", empty));
                plan.add(new PlanStep("handoffAddress", "转人工修改地址", empty));
        }
        return plan;
    }

    private String title(String intent, String number) {
        String suffix = number == null ? "" : "：" + number;
        switch (intent) {
            case "CANCEL_ORDER": return "取消订单" + suffix;
            case "CREATE_ORDER": return "用购物车创建订单";
            case "REFUND": return "申请退款" + suffix;
            case "URGE_ORDER": return "催单" + suffix;
            default: return "修改收货地址";
        }
    }

    private List<Map<String, Object>> summaries(List<Orders> orders) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Orders order : orders) {
            list.add(summary(order));
        }
        return list;
    }

    private Map<String, Object> summary(Orders order) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", order.getId());
        map.put("number", order.getNumber());
        map.put("status", order.getStatus());
        map.put("payStatus", order.getPayStatus());
        map.put("amount", order.getAmount());
        map.put("bizType", order.getBizType());
        map.put("orderTime", order.getOrderTime() == null ? null : order.getOrderTime().toString());
        map.put("address", order.getAddress());
        return map;
    }

    private AgentRun ownRun(Long userId, Long id) {
        AgentRun run = mapper.getRun(id);
        if (run == null || !run.getUserId().equals(userId)) {
            throw new IllegalArgumentException("任务不存在");
        }
        return run;
    }

    @Override
    @Transactional
    public Map<String, Object> cancel(Long userId, Long id, String comment) {
        AgentRun run = ownRun(userId, id);
        if ("SUCCEEDED".equals(run.getStatus()) || "FAILED".equals(run.getStatus())
                || "CANCELLED".equals(run.getStatus())) {
            throw new IllegalStateException("任务已结束");
        }
        run.setStatus("CANCELLED");
        run.setResultSummary(comment == null ? "用户取消任务" : comment);
        run.setFinishedAt(LocalDateTime.now());
        run.setUpdatedAt(LocalDateTime.now());
        mapper.updateRun(run);
        event(id, "RUN_CANCELLED", run.getResultSummary());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", run);
        return result;
    }

    @Override
    public List<Map<String, Object>> evalTeam() {
        String[][] cases = {
                {"取消订单 81", "ORDER_AGENT"},
                {"帮我把最近一笔订单取消", "ORDER_AGENT"},
                {"催一下订单 87", "URGE_AGENT"},
                {"帮我催单", "URGE_AGENT"},
                {"申请退款 86", "REFUND_AGENT"},
                {"这笔订单退款", "REFUND_AGENT"},
                {"用购物车下单", "ORDER_AGENT"},
                {"帮我下单", "ORDER_AGENT"},
                {"改一下收货地址", "GENERAL"},
                {"今天有什么推荐", "GENERAL"}
        };
        List<Map<String, Object>> out = new ArrayList<>();
        for (String[] c : cases) {
            String actual = AgentSpecialist.of(detectIntent(c[0]));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("message", c[0]);
            item.put("expected", c[1]);
            item.put("actual", actual);
            item.put("pass", c[1].equals(actual));
            out.add(item);
        }
        return out;
    }

    private String detectIntent(String text) {
        if (text == null) {
            return "GENERAL";
        }
        if (text.contains("退款")) {
            return "REFUND";
        }
        if (text.contains("下单")) {
            return "CREATE_ORDER";
        }
        if (text.contains("取消")) {
            return "CANCEL_ORDER";
        }
        if (text.contains("催")) {
            return "URGE_ORDER";
        }
        return "GENERAL";
    }

    private void event(Long runId, String type, String message) {
        mapper.insertEvent(AgentEvent.builder()
                .runId(runId).eventType(type).message(message).createdAt(LocalDateTime.now()).build());
    }

    private Map<String, Object> read(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, LinkedHashMap.class);
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("任务数据序列化失败", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<>();
    }

    private static class PlanStep {
        private final String tool;
        private final String title;
        private final Map<String, Object> args;

        private PlanStep(String tool, String title, Map<String, Object> args) {
            this.tool = tool;
            this.title = title;
            this.args = args;
        }
    }
}
