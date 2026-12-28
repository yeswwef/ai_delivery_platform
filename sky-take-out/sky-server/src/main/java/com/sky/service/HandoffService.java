package com.sky.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sky.entity.AiConversation;
import com.sky.entity.AiHandoffTicket;
import com.sky.entity.AiMessage;
import com.sky.entity.Employee;
import com.sky.entity.HandoffAgent;
import com.sky.entity.HandoffAgentScope;
import com.sky.entity.Merchant;
import com.sky.entity.Store;
import com.sky.mapper.AiMapper;
import com.sky.mapper.EmployeeMapper;
import com.sky.mapper.HandoffAgentMapper;
import com.sky.mapper.HandoffAgentScopeMapper;
import com.sky.mapper.HandoffStatsMapper;
import com.sky.mapper.HandoffTicketMapper;
import com.sky.mapper.StoreMapper;
import com.sky.server.HandoffWebSocketHub;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 转人工：真工单、人工模式、客服上线、自动分配、人工会话消息、实时推送与体验优化。
 */
@Slf4j
@Service
public class HandoffService {

    public static final String MODE_AI = "AI";
    public static final String MODE_HUMAN_WAITING = "HUMAN_WAITING";
    public static final String MODE_HUMAN_ACTIVE = "HUMAN_ACTIVE";

    public static final String AGENT_ONLINE = "ONLINE";
    public static final String AGENT_OFFLINE = "OFFLINE";
    public static final int MAX_TICKETS = 3;
    public static final int HEARTBEAT_TIMEOUT_SECONDS = 90;
    public static final int AGENT_REMIND_AFTER_SECONDS = 180;
    public static final int USER_REMIND_AFTER_SECONDS = 300;
    public static final int AUTO_CLOSE_AFTER_SECONDS = 600;

    private static final List<String> EXPLICIT_KEYWORDS = Arrays.asList(
            "转人工", "人工客服", "人工服务", "人工坐席", "找人工", "要人工", "人工介入");

    private static final List<String> BOUNDARY_MARKERS = Arrays.asList(
            "这个问题我暂时无法确认",
            "我暂时没想好，换个问法试试",
            "这个结论我暂时无法可靠确认",
            "现有资料不足以核实",
            "复杂任务暂时不可用",
            "已为你转人工",
            "登记转人工",
            // 注意：“转人工处理”过于宽泛，会把知识库里的“只记录需求并转人工处理”误判为需要转人工。
            "专家未返回");

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private AiMapper aiMapper;
    @Autowired
    private HandoffTicketMapper ticketMapper;
    @Autowired
    private HandoffAgentMapper agentMapper;
    @Autowired
    private HandoffAgentScopeMapper scopeMapper;
    @Autowired
    private HandoffStatsMapper statsMapper;
    @Autowired
    private StoreMapper storeMapper;
    @Autowired
    private EmployeeMapper employeeMapper;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public static String normalizeMode(String mode) {
        if (mode == null || mode.trim().isEmpty()) {
            return MODE_AI;
        }
        String m = mode.trim().toUpperCase();
        if (MODE_HUMAN_WAITING.equals(m) || MODE_HUMAN_ACTIVE.equals(m)) {
            return m;
        }
        return MODE_AI;
    }

    // ==================== 用户侧转人工 ====================

    @Transactional
    public Map<String, Object> intercept(Long userId, Long storeId, AiConversation conversation, String message) {
        if (conversation == null) {
            return null;
        }
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversation.getId());
        String mode = normalizeMode(conversation.getMode());
        if (active != null) {
            String want = modeOf(active);
            if (!want.equals(mode) || !active.getId().equals(conversation.getHandoffTicketId())) {
                aiMapper.updateConversationHandoff(conversation.getId(), want, active.getId());
                conversation.setMode(want);
                conversation.setHandoffTicketId(active.getId());
            }
            AiMessage userMessage = insertMessage(conversation.getId(), "user", userId, message, null);
            ticketMapper.updateLastUserMessage(active.getId());
            pushMessage(active, userMessage);
            String reply = waitingReply(active);
            Map<String, Object> handoff = handoffInfo(active);
            AiMessage replyMessage = insertMessage(conversation.getId(), "assistant", reply, handoffMeta(handoff));
            aiMapper.touchConversation(conversation.getId());
            pushMessage(active, replyMessage);
            return handoffResult(conversation.getId(), reply, handoff);
        }
        if (!MODE_AI.equals(mode)) {
            aiMapper.updateConversationHandoff(conversation.getId(), MODE_AI, null);
            conversation.setMode(MODE_AI);
            conversation.setHandoffTicketId(null);
        }
        if (containsExplicitKeyword(message)) {
            insertMessage(conversation.getId(), "user", message, null);
            return openTicketResponse(userId, storeId, conversation,
                    "USER_KEYWORD", "用户主动要求转人工：" + safeText(message, 120));
        }
        return null;
    }

    @Transactional
    public Map<String, Object> autoHandoff(AiConversation conversation, Long userId, Long storeId,
                                           String route, Map<String, Object> meta, String answer) {
        if (conversation == null || !MODE_AI.equals(normalizeMode(conversation.getMode()))) {
            return null;
        }
        if (ticketMapper.getActiveByConversation(conversation.getId()) != null) {
            return null;
        }
        String triggerType = null;
        String reason = null;
        if ("HANDOFF".equalsIgnoreCase(route)) {
            triggerType = "AI_BOUNDARY";
            reason = "路由判定需要人工核实";
        } else if (meta != null && Boolean.FALSE.equals(meta.get("verified"))) {
            triggerType = "VERIFY_FAILED";
            Object issues = meta.get("verifyIssues");
            reason = "答案校验未通过" + (issues == null ? "" : "：" + safeText(String.valueOf(issues), 300));
        } else if ("WORKFLOW".equalsIgnoreCase(route) && answer != null
                && (answer.contains("复杂任务暂时不可用") || answer.contains("专家未返回"))) {
            triggerType = "WORKFLOW_FAILED";
            reason = "多 Agent 处理失败";
        } else if (answer != null && containsBoundaryMarker(answer)) {
            triggerType = "AI_BOUNDARY";
            reason = "AI 回答到达边界：" + safeText(answer, 120);
        }
        if (triggerType == null) {
            return null;
        }
        AiHandoffTicket ticket = createTicket(userId, storeId, conversation, triggerType, reason);
        if (ticket == null) {
            return null;
        }
        pushHandoffUpdate(ticket);
        if ("WAITING".equals(ticket.getStatus())) {
            notifyQueueChanged();
        } else {
            HandoffWebSocketHub.sendToAgent(ticket.getAgentId(), "TICKET_ASSIGNED",
                    single("ticketId", ticket.getId()));
        }
        return handoffInfo(ticket);
    }

    @Transactional
    public Map<String, Object> requestManual(Long userId, Long conversationId, String reason) {
        AiConversation conversation = loadOwnedConversation(userId, conversationId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversationId);
        if (active != null) {
            aiMapper.updateConversationHandoff(conversationId, modeOf(active), active.getId());
            conversation.setMode(modeOf(active));
            conversation.setHandoffTicketId(active.getId());
            AiMessage userMessage = insertMessage(conversationId, "user", userId, "用户申请转人工", null);
            ticketMapper.updateLastUserMessage(active.getId());
            pushMessage(active, userMessage);
            String reply = waitingReply(active);
            Map<String, Object> handoff = handoffInfo(active);
            AiMessage replyMessage = insertMessage(conversationId, "assistant", reply, handoffMeta(handoff));
            aiMapper.touchConversation(conversationId);
            pushMessage(active, replyMessage);
            pushHandoffUpdate(active);
            return handoffResult(conversationId, reply, handoff);
        }
        insertMessage(conversationId, "user", userId, "用户申请转人工", null);
        String triggerReason = reason == null || reason.trim().isEmpty() ? "用户点击转人工" : safeText(reason, 300);
        return openTicketResponse(userId, conversation.getStoreId(), conversation, "USER_REQUEST", triggerReason);
    }

    @Transactional
    public Map<String, Object> status(Long userId, Long conversationId) {
        AiConversation conversation = loadOwnedConversation(userId, conversationId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversationId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversationId);
        if (active != null) {
            String mode = modeOf(active);
            if (!mode.equals(normalizeMode(conversation.getMode()))
                    || !active.getId().equals(conversation.getHandoffTicketId())) {
                aiMapper.updateConversationHandoff(conversationId, mode, active.getId());
            }
            result.put("mode", mode);
            result.put("handoff", handoffInfo(active));
            result.put("pendingRating", null);
        } else {
            if (!MODE_AI.equals(normalizeMode(conversation.getMode()))) {
                aiMapper.updateConversationHandoff(conversationId, MODE_AI, null);
            }
            result.put("mode", MODE_AI);
            result.put("handoff", null);
            AiHandoffTicket closed = ticketMapper.findLatestUnratedClosed(conversationId);
            result.put("pendingRating", closed == null ? null : ratingInfo(closed));
        }
        return result;
    }

    @Transactional
    public Map<String, Object> cancel(Long userId, Long conversationId) {
        AiConversation conversation = loadOwnedConversation(userId, conversationId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversationId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversationId);
        if (active != null) {
            if (MODE_HUMAN_ACTIVE.equals(modeOf(active))) {
                throw new IllegalArgumentException("人工客服已接入，暂时不能取消转接");
            }
            ticketMapper.closeWaiting(active.getId());
            aiMapper.updateConversationHandoff(conversationId, MODE_AI, null);
            conversation.setMode(MODE_AI);
            conversation.setHandoffTicketId(null);
            String reply = "已取消转接，继续由 AI 管家为你服务。";
            AiMessage replyMessage = insertMessage(conversationId, "assistant", reply, null);
            aiMapper.touchConversation(conversationId);
            pushMessage(active, replyMessage);
            pushClosed(active, "用户取消转接", false, false);
            notifyQueueChanged();
            result.put("mode", MODE_AI);
            result.put("handoff", null);
            result.put("answer", reply);
        } else {
            if (!MODE_AI.equals(normalizeMode(conversation.getMode()))) {
                aiMapper.updateConversationHandoff(conversationId, MODE_AI, null);
            }
            result.put("mode", MODE_AI);
            result.put("handoff", null);
            result.put("answer", "当前没有进行中的人工转接。");
        }
        return result;
    }

    @Transactional
    public AiMessage userSendMessage(Long userId, Long conversationId, String content) {
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }
        String text = content.trim();
        if (text.length() > 1000) {
            throw new IllegalArgumentException("消息内容不能超过1000字");
        }
        AiConversation conversation = loadOwnedConversation(userId, conversationId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversationId);
        if (active == null) {
            throw new IllegalArgumentException("当前没有进行中的人工服务");
        }
        if (!"ACTIVE".equals(active.getStatus())) {
            throw new IllegalArgumentException("正在等待客服接入，请稍后再发送消息");
        }
        AiMessage msg = insertMessage(conversationId, "user", userId, text, null);
        ticketMapper.updateLastUserMessage(active.getId());
        aiMapper.touchConversation(conversationId);
        pushMessage(active, msg);
        return msg;
    }

    public List<AiMessage> userMessages(Long userId, Long conversationId, Long afterId) {
        AiConversation conversation = loadOwnedConversation(userId, conversationId);
        if (conversation == null) {
            throw new IllegalArgumentException("会话不存在或无权访问");
        }
        long after = afterId == null ? 0L : Math.max(0L, afterId);
        return aiMapper.listMessagesAfter(conversationId, after, 100);
    }

    @Transactional
    public Map<String, Object> rateTicket(Long userId, Long ticketId, String rating, String comment) {
        if (ticketId == null) {
            throw new IllegalArgumentException("工单不能为空");
        }
        String value = rating == null ? "" : rating.trim().toUpperCase();
        if (!"SATISFIED".equals(value) && !"UNSATISFIED".equals(value)) {
            throw new IllegalArgumentException("请选择满意或不满意");
        }
        String text = comment == null ? null : comment.trim();
        if (text != null && text.length() > 255) {
            text = text.substring(0, 255);
        }
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (!userId.equals(ticket.getUserId())) {
            throw new IllegalArgumentException("无权评价该会话");
        }
        if (ticketMapper.rateTicket(ticketId, userId, value, text) == 0) {
            throw new IllegalArgumentException("该会话暂不可评价或已经评价");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticketId", ticketId);
        result.put("rating", value);
        result.put("comment", text);
        return result;
    }

    // ==================== 客服侧 ====================

    @Transactional
    public Map<String, Object> agentOnline(Long employeeId) {
        Employee employee = employeeMapper.getById(employeeId);
        if (employee == null) {
            throw new IllegalArgumentException("员工不存在");
        }
        String displayName = employee.getName() != null && !employee.getName().trim().isEmpty()
                ? employee.getName().trim() : employee.getUsername();
        agentMapper.upsertOnline(employeeId, displayName);
        agentMapper.reconcileActiveTickets(employeeId);
        int assigned = assignPendingInternal();
        if (assigned > 0) {
            log.info("客服上线后自动分配 {} 个等待工单", assigned);
        }
        notifyQueueChanged();
        return agentInfo(employeeId);
    }

    @Transactional
    public Map<String, Object> agentHeartbeat(Long employeeId) {
        HandoffAgent agent = agentMapper.getByEmployeeId(employeeId);
        if (agent == null || !AGENT_ONLINE.equals(agent.getStatus())) {
            return agentInfo(employeeId);
        }
        agentMapper.heartbeat(employeeId);
        int assigned = assignPendingInternal();
        if (assigned > 0) {
            notifyQueueChanged();
        }
        return agentInfo(employeeId);
    }

    @Transactional
    public Map<String, Object> agentOffline(Long employeeId) {
        requeueAgentTickets(employeeId, true);
        agentMapper.offline(employeeId);
        assignPendingInternal();
        notifyQueueChanged();
        return agentInfo(employeeId);
    }

    /**
     * 定时任务：心跳超时的客服标记离线，其进行中的会话退回等待队列并尝试重新分配。
     */
    @Transactional
    public int expireAgentsAndReassign() {
        LocalDateTime cutoff = heartbeatCutoff();
        List<HandoffAgent> expired = agentMapper.listExpired(cutoff);
        int changed = 0;
        for (HandoffAgent agent : expired) {
            int requeued = requeueAgentTickets(agent.getEmployeeId(), true);
            agentMapper.offline(agent.getEmployeeId());
            changed += requeued;
            log.warn("客服心跳超时离线: employeeId={}, requeued={}", agent.getEmployeeId(), requeued);
        }
        int assigned = assignPendingInternal();
        if (changed > 0 || assigned > 0) {
            notifyQueueChanged();
        }
        return changed;
    }

    public Map<String, Object> agentInfo(Long employeeId) {
        HandoffAgent agent = agentMapper.getByEmployeeId(employeeId);
        LocalDateTime cutoff = heartbeatCutoff();
        boolean fresh = agent != null && AGENT_ONLINE.equals(agent.getStatus())
                && agent.getLastHeartbeat() != null && agent.getLastHeartbeat().isAfter(cutoff);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("employeeId", employeeId);
        result.put("online", fresh);
        result.put("status", fresh ? AGENT_ONLINE : AGENT_OFFLINE);
        result.put("displayName", agent == null ? "" : (agent.getDisplayName() == null ? "" : agent.getDisplayName()));
        result.put("activeTickets", fresh && agent.getActiveTickets() != null ? agent.getActiveTickets() : 0);
        result.put("maxTickets", MAX_TICKETS);
        result.put("waitingCount", ticketMapper.countWaiting());
        result.put("onlineAgents", agentMapper.countOnline(cutoff));
        result.put("availableAgents", agentMapper.countAvailable(MAX_TICKETS, cutoff));
        result.put("lastHeartbeat", agent == null || agent.getLastHeartbeat() == null
                ? null : agent.getLastHeartbeat().format(TIME_FORMAT));
        return result;
    }

    public List<Map<String, Object>> agentTickets(Long employeeId, String box) {
        String b = box == null ? "mine" : box.trim().toLowerCase();
        if ("waiting".equals(b)) {
            List<Map<String, Object>> all = ticketMapper.listWaitingViews();
            if (scopeMapper.listByEmployee(employeeId).isEmpty()) {
                return all;
            }
            List<Map<String, Object>> filtered = new ArrayList<>();
            for (Map<String, Object> view : all) {
                Object sid = view.get("storeId");
                Long storeId = sid instanceof Number ? ((Number) sid).longValue() : null;
                if (canHandleStore(employeeId, storeId)) {
                    filtered.add(view);
                }
            }
            return filtered;
        }
        if ("closed".equals(b)) {
            return ticketMapper.listClosedViewsByAgent(employeeId);
        }
        if ("mine".equals(b) || "active".equals(b)) {
            return ticketMapper.listActiveViewsByAgent(employeeId);
        }
        throw new IllegalArgumentException("不支持的工单列表类型");
    }

    public Map<String, Object> ticketDetail(Long employeeId, Long ticketId) {
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (ticket.getAgentId() != null && !ticket.getAgentId().equals(employeeId)
                && !"CLOSED".equals(ticket.getStatus())) {
            throw new IllegalArgumentException("无权查看该人工会话");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ticket", ticketMapper.getView(ticketId));
        result.put("messages", aiMapper.listMessagesAll(ticket.getConversationId()));
        return result;
    }

    public Map<String, Object> scopeOptions() {
        List<Employee> employees = scopeMapper.listHandoffEmployees();
        Map<Long, HandoffAgent> agents = new HashMap<>();
        for (HandoffAgent agent : agentMapper.listAll()) {
            agents.put(agent.getEmployeeId(), agent);
        }
        Map<Long, List<HandoffAgentScope>> grouped = new HashMap<>();
        for (HandoffAgentScope scope : scopeMapper.listAll()) {
            grouped.computeIfAbsent(scope.getEmployeeId(), k -> new ArrayList<>()).add(scope);
        }
        LocalDateTime cutoff = heartbeatCutoff();
        List<Map<String, Object>> agentList = new ArrayList<>();
        for (Employee employee : employees) {
            HandoffAgent agent = agents.get(employee.getId());
            boolean online = agent != null && AGENT_ONLINE.equals(agent.getStatus())
                    && agent.getLastHeartbeat() != null && !agent.getLastHeartbeat().isBefore(cutoff);
            List<HandoffAgentScope> scopes = grouped.get(employee.getId());
            List<Long> merchantIds = new ArrayList<>();
            List<Long> storeIds = new ArrayList<>();
            if (scopes != null) {
                for (HandoffAgentScope scope : scopes) {
                    if (scope.getMerchantId() != null) merchantIds.add(scope.getMerchantId());
                    if (scope.getStoreId() != null) storeIds.add(scope.getStoreId());
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("employeeId", employee.getId());
            row.put("name", employee.getName() != null && !employee.getName().trim().isEmpty()
                    ? employee.getName().trim() : employee.getUsername());
            row.put("username", employee.getUsername());
            row.put("roleCode", employee.getRoleCode());
            row.put("online", online);
            row.put("status", online ? AGENT_ONLINE : AGENT_OFFLINE);
            row.put("activeTickets", agent != null && agent.getActiveTickets() != null ? agent.getActiveTickets() : 0);
            row.put("scopeAll", merchantIds.isEmpty() && storeIds.isEmpty());
            row.put("merchantIds", merchantIds);
            row.put("storeIds", storeIds);
            agentList.add(row);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("agents", agentList);
        result.put("merchants", scopeMapper.listMerchants());
        result.put("stores", scopeMapper.listStores());
        return result;
    }

    @Transactional
    public Map<String, Object> saveAgentScopes(Long employeeId, List<Long> merchantIds, List<Long> storeIds) {
        if (employeeId == null) {
            throw new IllegalArgumentException("员工不能为空");
        }
        boolean eligible = false;
        for (Employee employee : scopeMapper.listHandoffEmployees()) {
            if (employeeId.equals(employee.getId())) {
                eligible = true;
                break;
            }
        }
        if (!eligible) {
            throw new IllegalArgumentException("该员工没有人工客服权限");
        }
        LinkedHashSet<Long> merchantSet = new LinkedHashSet<>();
        if (merchantIds != null) {
            for (Long id : merchantIds) {
                if (id != null) merchantSet.add(id);
            }
        }
        LinkedHashSet<Long> storeSet = new LinkedHashSet<>();
        if (storeIds != null) {
            for (Long id : storeIds) {
                if (id != null) storeSet.add(id);
            }
        }
        Set<Long> validMerchants = new HashSet<>();
        for (Merchant merchant : scopeMapper.listMerchants()) {
            validMerchants.add(merchant.getId());
        }
        for (Long id : merchantSet) {
            if (!validMerchants.contains(id)) {
                throw new IllegalArgumentException("商户不存在: " + id);
            }
        }
        Map<Long, Store> storeMap = new HashMap<>();
        for (Store store : scopeMapper.listStores()) {
            storeMap.put(store.getId(), store);
        }
        for (Long id : storeSet) {
            if (!storeMap.containsKey(id)) {
                throw new IllegalArgumentException("门店不存在: " + id);
            }
        }
        scopeMapper.deleteByEmployee(employeeId);
        for (Long merchantId : merchantSet) {
            scopeMapper.insert(HandoffAgentScope.builder()
                    .employeeId(employeeId).merchantId(merchantId).build());
        }
        for (Long storeId : storeSet) {
            scopeMapper.insert(HandoffAgentScope.builder()
                    .employeeId(employeeId)
                    .storeId(storeId).build());
        }
        assignPendingInternal();
        notifyQueueChanged();
        return scopeOptions();
    }

    public Map<String, Object> handoffStats(Integer days) {
        int d = days == null || days < 1 ? 7 : Math.min(days, 90);
        LocalDate today = LocalDate.now();
        LocalDateTime start = today.minusDays(d - 1).atStartOfDay();
        LocalDateTime end = today.plusDays(1).atStartOfDay();
        LocalDateTime cutoff = heartbeatCutoff();
        Map<String, Object> raw = statsMapper.summary(start, end);
        Map<String, Object> summary = new LinkedHashMap<>();
        int rated = intValue(raw, "ratedTickets");
        int satisfied = intValue(raw, "satisfied");
        summary.put("closedTickets", intValue(raw, "closedTickets"));
        summary.put("ratedTickets", rated);
        summary.put("satisfied", satisfied);
        summary.put("unsatisfied", intValue(raw, "unsatisfied"));
        summary.put("unrated", intValue(raw, "unrated"));
        summary.put("satisfactionRate", rated > 0 ? Math.round(satisfied * 1000.0 / rated) / 10.0 : null);
        summary.put("autoClosed", intValue(raw, "autoClosed"));
        summary.put("avgSessionSeconds", longValue(raw, "avgSessionSeconds"));
        summary.put("avgFirstResponseSeconds", longValue(raw, "avgFirstResponseSeconds"));
        summary.put("waitingCount", ticketMapper.countWaiting());
        summary.put("activeCount", ticketMapper.countActive());
        summary.put("onlineAgents", agentMapper.countOnline(cutoff));
        summary.put("availableAgents", agentMapper.countAvailable(MAX_TICKETS, cutoff));
        List<Map<String, Object>> agents = new ArrayList<>();
        List<Map<String, Object>> rawAgents = statsMapper.agentStats(start, end, cutoff);
        if (rawAgents != null) {
            for (Map<String, Object> row : rawAgents) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("employeeId", longValue(row, "employeeId"));
                item.put("displayName", row.get("displayName"));
                boolean online = intValue(row, "online") == 1;
                item.put("online", online);
                item.put("status", online ? AGENT_ONLINE : AGENT_OFFLINE);
                item.put("activeTickets", intValue(row, "activeTickets"));
                int agentClosed = intValue(row, "closedTickets");
                int agentRated = intValue(row, "ratedTickets");
                int agentSatisfied = intValue(row, "satisfied");
                item.put("closedTickets", agentClosed);
                item.put("ratedTickets", agentRated);
                item.put("satisfied", agentSatisfied);
                item.put("unsatisfied", intValue(row, "unsatisfied"));
                item.put("unrated", intValue(row, "unrated"));
                item.put("satisfactionRate", agentRated > 0
                        ? Math.round(agentSatisfied * 1000.0 / agentRated) / 10.0 : null);
                item.put("autoClosed", intValue(row, "autoClosed"));
                item.put("avgSessionSeconds", longValue(row, "avgSessionSeconds"));
                item.put("avgFirstResponseSeconds", longValue(row, "avgFirstResponseSeconds"));
                agents.add(item);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", d);
        result.put("from", start.format(TIME_FORMAT));
        result.put("to", today.atTime(23, 59, 59).format(TIME_FORMAT));
        result.put("summary", summary);
        result.put("agents", agents);
        result.put("alerts", ticketMapper.listQualityAlerts(start, end, 20));
        return result;
    }

    private int intValue(Map<String, Object> row, String key) {
        if (row == null) {
            return 0;
        }
        Object value = row.get(key);
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception e) {
            return 0;
        }
    }

    private Long longValue(Map<String, Object> row, String key) {
        if (row == null) {
            return null;
        }
        Object value = row.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (Exception e) {
            return null;
        }
    }

    public Map<String, Object> handoffHistory(String keyword, String status, String rating, Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 20 : Math.min(size, 50);
        String kw = keyword == null ? null : safeText(keyword.trim(), 100);
        if (kw != null && kw.isEmpty()) {
            kw = null;
        }
        String st = status == null ? null : status.trim().toUpperCase();
        if (st != null && !Arrays.asList("WAITING", "ACTIVE", "CLOSED").contains(st)) {
            st = null;
        }
        String rt = rating == null ? null : rating.trim().toUpperCase();
        if (rt != null && !Arrays.asList("SATISFIED", "UNSATISFIED", "UNRATED").contains(rt)) {
            rt = null;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> list = ticketMapper.listHistoryViews(kw, st, rt, s, (p - 1) * s);
        int total = ticketMapper.countHistoryViews(kw, st, rt);
        result.put("list", list);
        result.put("total", total);
        result.put("page", p);
        result.put("size", s);
        return result;
    }

    @Transactional
    public Map<String, Object> acceptTicket(Long employeeId, Long ticketId) {
        HandoffAgent agent = agentMapper.getByEmployeeId(employeeId);
        LocalDateTime cutoff = heartbeatCutoff();
        if (agent == null || !AGENT_ONLINE.equals(agent.getStatus())
                || agent.getLastHeartbeat() == null || agent.getLastHeartbeat().isBefore(cutoff)) {
            throw new IllegalArgumentException("请先上线并保持心跳后再接入");
        }
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (!"WAITING".equals(ticket.getStatus())) {
            throw new IllegalArgumentException("该工单已被其他客服接入或已结束");
        }
        if (!canHandleStore(employeeId, ticket.getStoreId())) {
            throw new IllegalArgumentException("该工单不在你的服务范围");
        }
        if (!assignTicket(ticket, agent, true)) {
            throw new IllegalArgumentException("该工单已被接入或当前接待已满");
        }
        notifyQueueChanged();
        return ticketMapper.getView(ticketId);
    }

    @Transactional
    public AiMessage agentSendMessage(Long employeeId, Long ticketId, String content) {
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }
        String text = content.trim();
        if (text.length() > 1000) {
            throw new IllegalArgumentException("消息内容不能超过1000字");
        }
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (!"ACTIVE".equals(ticket.getStatus()) || !employeeId.equals(ticket.getAgentId())) {
            throw new IllegalArgumentException("该会话未分配给你，或已结束");
        }
        AiMessage msg = insertMessage(ticket.getConversationId(), "agent", employeeId, text, null);
        ticketMapper.updateLastAgentMessage(ticketId);
        aiMapper.touchConversation(ticket.getConversationId());
        pushMessage(ticket, msg);
        return msg;
    }

    @Transactional
    public Map<String, Object> agentCloseTicket(Long employeeId, Long ticketId, String reason) {
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (!"ACTIVE".equals(ticket.getStatus()) || !employeeId.equals(ticket.getAgentId())) {
            throw new IllegalArgumentException("该会话未分配给你，或已结束");
        }
        String closeReason = reason == null || reason.trim().isEmpty() ? "客服结束会话" : safeText(reason, 250);
        if (ticketMapper.closeActive(ticketId, employeeId, employeeId, closeReason) == 0) {
            throw new IllegalArgumentException("工单状态已变化，请刷新列表");
        }
        agentMapper.decrementLoad(employeeId);
        aiMapper.updateConversationHandoff(ticket.getConversationId(), MODE_AI, null);
        insertAndPush(ticket, "system",
                "本次人工服务已结束，已切回 AI 管家。有新问题可以继续问我。", null);
        aiMapper.touchConversation(ticket.getConversationId());
        pushClosed(ticket, closeReason, false, true);
        HandoffWebSocketHub.sendToAgent(employeeId, "TICKET_CLOSED", single("ticketId", ticketId));
        assignPendingInternal();
        notifyQueueChanged();
        return ticketMapper.getView(ticketId);
    }

    @Transactional
    public Map<String, Object> transferTicket(Long employeeId, Long ticketId) {
        AiHandoffTicket ticket = ticketMapper.getById(ticketId);
        if (ticket == null) {
            throw new IllegalArgumentException("工单不存在");
        }
        if (!"ACTIVE".equals(ticket.getStatus()) || !employeeId.equals(ticket.getAgentId())) {
            throw new IllegalArgumentException("该会话未分配给你，或已结束");
        }
        HandoffAgent target = pickAgentForStore(ticket.getStoreId(), employeeId);
        if (target == null) {
            throw new IllegalArgumentException("暂无其他可接待的在线客服");
        }
        if (agentMapper.incrementLoad(target.getEmployeeId(), MAX_TICKETS) == 0) {
            throw new IllegalArgumentException("暂无其他可接待的在线客服");
        }
        if (ticketMapper.transfer(ticketId, employeeId, target.getEmployeeId()) == 0) {
            agentMapper.decrementLoad(target.getEmployeeId());
            throw new IllegalArgumentException("工单状态已变化，请刷新列表");
        }
        agentMapper.decrementLoad(employeeId);
        String oldName = displayName(employeeId);
        String newName = target.getDisplayName() == null || target.getDisplayName().trim().isEmpty()
                ? "人工客服" : target.getDisplayName().trim();
        AiHandoffTicket fresh = ticketMapper.getById(ticketId);
        insertAndPush(fresh, "system",
                "客服（" + oldName + "）已将你转接给客服（" + newName + "），请继续对话。", null);
        aiMapper.touchConversation(ticket.getConversationId());
        HandoffWebSocketHub.sendToAgent(employeeId, "TICKET_REMOVED", single("ticketId", ticketId));
        HandoffWebSocketHub.sendToAgent(target.getEmployeeId(), "TICKET_ASSIGNED", single("ticketId", ticketId));
        pushHandoffUpdate(fresh);
        notifyQueueChanged();
        return ticketMapper.getView(ticketId);
    }

    /**
     * 定时任务：处理人工会话超时提醒与自动关闭。
     */
    @Transactional
    public int processTimeouts() {
        List<AiHandoffTicket> activeList = ticketMapper.listActiveForTimeout();
        LocalDateTime now = LocalDateTime.now();
        int closed = 0;
        for (AiHandoffTicket ticket : activeList) {
            if (ticket.getAwaitingSince() == null) {
                continue;
            }
            long waited = Duration.between(ticket.getAwaitingSince(), now).getSeconds();
            String awaitingRole = ticket.getAwaitingRole();
            if (waited >= AUTO_CLOSE_AFTER_SECONDS) {
                String reason = "AGENT".equals(awaitingRole)
                        ? "客服长时间未响应，本次人工服务已自动结束"
                        : "用户长时间未响应，本次人工服务已自动结束";
                if (autoCloseTicket(ticket, reason)) {
                    closed++;
                }
                continue;
            }
            if ("AGENT".equals(awaitingRole) && waited >= AGENT_REMIND_AFTER_SECONDS
                    && ticket.getAgentRemindedAt() == null && ticket.getAgentId() != null) {
                if (ticketMapper.markAgentReminded(ticket.getId()) > 0) {
                    Map<String, Object> notice = single("ticketId", ticket.getId());
                    notice.put("message", "用户消息已等待较长时间，请尽快回复。");
                    HandoffWebSocketHub.sendToAgent(ticket.getAgentId(), "HANDOFF_REMINDER", notice);
                }
            } else if ("USER".equals(awaitingRole) && waited >= USER_REMIND_AFTER_SECONDS
                    && ticket.getUserRemindedAt() == null) {
                if (ticketMapper.markUserReminded(ticket.getId()) > 0) {
                    insertAndPush(ticket, "system",
                            "您已超过 5 分钟未回复，如无需继续咨询，本次人工服务将自动结束。", null);
                    aiMapper.touchConversation(ticket.getConversationId());
                    Map<String, Object> notice = single("ticketId", ticket.getId());
                    notice.put("message", "客服正在等待你的回复，超过 10 分钟未响应会话将自动结束。");
                    HandoffWebSocketHub.sendToUser(ticket.getUserId(), "HANDOFF_REMINDER", notice);
                }
            }
        }
        if (closed > 0) {
            notifyQueueChanged();
        }
        return closed;
    }

    // ==================== 公共/内部 ====================

    public boolean containsExplicitKeyword(String message) {
        if (message == null) {
            return false;
        }
        for (String key : EXPLICIT_KEYWORDS) {
            if (message.contains(key)) {
                return true;
            }
        }
        return false;
    }

    public boolean containsBoundaryMarker(String answer) {
        if (answer == null) {
            return false;
        }
        for (String marker : BOUNDARY_MARKERS) {
            if (answer.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private boolean autoCloseTicket(AiHandoffTicket ticket, String reason) {
        if (ticketMapper.autoCloseActive(ticket.getId(), reason) == 0) {
            return false;
        }
        if (ticket.getAgentId() != null) {
            agentMapper.decrementLoad(ticket.getAgentId());
        }
        aiMapper.updateConversationHandoff(ticket.getConversationId(), MODE_AI, null);
        insertAndPush(ticket, "system",
                "由于长时间未响应，本次人工服务已自动结束，已切回 AI 管家。", null);
        aiMapper.touchConversation(ticket.getConversationId());
        pushClosed(ticket, reason, true, true);
        if (ticket.getAgentId() != null) {
            HandoffWebSocketHub.sendToAgent(ticket.getAgentId(), "TICKET_CLOSED", single("ticketId", ticket.getId()));
        }
        assignPendingInternal();
        return true;
    }

    private int assignPendingInternal() {
        int assigned = 0;
        List<AiHandoffTicket> waitingList = ticketMapper.listWaiting();
        for (AiHandoffTicket waiting : waitingList) {
            HandoffAgent agent = pickAgentForStore(waiting.getStoreId(), null);
            if (agent == null) {
                continue;
            }
            if (assignTicket(waiting, agent, true)) {
                assigned++;
            }
        }
        return assigned;
    }

    private HandoffAgent pickAgentForStore(Long storeId, Long excludeEmployeeId) {
        LocalDateTime cutoff = heartbeatCutoff();
        if (storeId != null) {
            Store store = storeMapper.getById(storeId);
            Long merchantId = store == null ? null : store.getMerchantId();
            HandoffAgent scoped = agentMapper.pickScopedAvailable(storeId, merchantId, MAX_TICKETS, cutoff, excludeEmployeeId);
            if (scoped != null) {
                return scoped;
            }
        }
        return agentMapper.pickGlobalAvailable(MAX_TICKETS, cutoff, excludeEmployeeId);
    }

    private int countOnlineForStore(Long storeId) {
        LocalDateTime cutoff = heartbeatCutoff();
        if (storeId == null) {
            return agentMapper.countOnline(cutoff);
        }
        Store store = storeMapper.getById(storeId);
        Long merchantId = store == null ? null : store.getMerchantId();
        return agentMapper.countScopedOnline(storeId, merchantId, cutoff) + agentMapper.countGlobalOnline(cutoff);
    }

    private int countAvailableForStore(Long storeId) {
        LocalDateTime cutoff = heartbeatCutoff();
        if (storeId == null) {
            return agentMapper.countAvailable(MAX_TICKETS, cutoff);
        }
        Store store = storeMapper.getById(storeId);
        Long merchantId = store == null ? null : store.getMerchantId();
        return agentMapper.countScopedAvailable(storeId, merchantId, MAX_TICKETS, cutoff)
                + agentMapper.countGlobalAvailable(MAX_TICKETS, cutoff);
    }

    private boolean canHandleStore(Long employeeId, Long storeId) {
        List<HandoffAgentScope> scopes = scopeMapper.listByEmployee(employeeId);
        if (scopes == null || scopes.isEmpty()) {
            return true;
        }
        if (storeId == null) {
            return false;
        }
        Store store = storeMapper.getById(storeId);
        Long merchantId = store == null ? null : store.getMerchantId();
        for (HandoffAgentScope scope : scopes) {
            if (scope.getStoreId() != null && scope.getStoreId().equals(storeId)) {
                return true;
            }
            if (scope.getMerchantId() != null && merchantId != null && scope.getMerchantId().equals(merchantId)) {
                return true;
            }
        }
        return false;
    }

    private boolean assignTicket(AiHandoffTicket ticket, HandoffAgent agent, boolean notifyUser) {
        if (agentMapper.incrementLoad(agent.getEmployeeId(), MAX_TICKETS) == 0) {
            return false;
        }
        if (ticketMapper.assign(ticket.getId(), agent.getEmployeeId()) == 0) {
            agentMapper.decrementLoad(agent.getEmployeeId());
            return false;
        }
        ticket.setStatus("ACTIVE");
        ticket.setAgentId(agent.getEmployeeId());
        ticket.setAssignedAt(LocalDateTime.now());
        activateConversation(ticket, agent, notifyUser);
        HandoffWebSocketHub.sendToAgent(agent.getEmployeeId(), "TICKET_ASSIGNED", single("ticketId", ticket.getId()));
        if (notifyUser) {
            pushHandoffUpdate(ticket);
        }
        return true;
    }

    private void activateConversation(AiHandoffTicket ticket, HandoffAgent agent, boolean notifyUser) {
        aiMapper.updateConversationHandoff(ticket.getConversationId(), MODE_HUMAN_ACTIVE, ticket.getId());
        if (notifyUser) {
            String name = agent.getDisplayName() == null || agent.getDisplayName().trim().isEmpty()
                    ? "人工客服" : agent.getDisplayName().trim();
            insertAndPush(ticket, "system",
                    "人工客服（" + name + "）已接入，请直接发送消息。", null);
            aiMapper.touchConversation(ticket.getConversationId());
        }
    }

    private int requeueAgentTickets(Long employeeId, boolean notifyUser) {
        List<AiHandoffTicket> activeList = ticketMapper.listActiveByAgent(employeeId);
        int count = 0;
        for (AiHandoffTicket ticket : activeList) {
            if (ticketMapper.requeue(ticket.getId()) == 0) {
                continue;
            }
            aiMapper.updateConversationHandoff(ticket.getConversationId(), MODE_HUMAN_WAITING, ticket.getId());
            AiHandoffTicket fresh = ticketMapper.getById(ticket.getId());
            if (notifyUser) {
                insertAndPush(fresh, "system",
                        "人工客服暂时离线，已为你重新排队，请稍候。", null);
                aiMapper.touchConversation(ticket.getConversationId());
            }
            HandoffWebSocketHub.sendToAgent(employeeId, "TICKET_REMOVED", single("ticketId", ticket.getId()));
            if (fresh != null) {
                pushHandoffUpdate(fresh);
            }
            count++;
        }
        return count;
    }

    private Map<String, Object> openTicketResponse(Long userId, Long storeId, AiConversation conversation,
                                                   String triggerType, String reason) {
        AiHandoffTicket active = ticketMapper.getActiveByConversation(conversation.getId());
        if (active == null) {
            active = createTicket(userId, storeId, conversation, triggerType, reason);
        } else {
            aiMapper.updateConversationHandoff(conversation.getId(), modeOf(active), active.getId());
            conversation.setMode(modeOf(active));
            conversation.setHandoffTicketId(active.getId());
        }
        String reply = waitingReply(active);
        Map<String, Object> handoff = handoffInfo(active);
        insertMessage(conversation.getId(), "assistant", reply, handoffMeta(handoff));
        aiMapper.touchConversation(conversation.getId());
        pushHandoffUpdate(active);
        notifyQueueChanged();
        return handoffResult(conversation.getId(), reply, handoff);
    }

    private AiHandoffTicket createTicket(Long userId, Long storeId, AiConversation conversation,
                                         String triggerType, String reason) {
        AiHandoffTicket ticket = AiHandoffTicket.builder()
                .conversationId(conversation.getId())
                .userId(userId)
                .storeId(storeId != null ? storeId : conversation.getStoreId())
                .status("WAITING")
                .triggerType(triggerType)
                .triggerReason(safeText(reason, 450))
                .build();
        ticketMapper.insert(ticket);
        AiHandoffTicket saved = ticketMapper.getById(ticket.getId());
        if (saved == null) {
            throw new IllegalStateException("创建人工工单失败");
        }
        // 有空闲在线客服时立即分配（按门店/商户范围优先，无范围客服则回退全局客服）
        HandoffAgent agent = pickAgentForStore(saved.getStoreId(), null);
        if (agent != null) {
            assignTicket(saved, agent, false);
            saved = ticketMapper.getById(saved.getId());
        }
        aiMapper.updateConversationHandoff(conversation.getId(), modeOf(saved), saved.getId());
        conversation.setMode(modeOf(saved));
        conversation.setHandoffTicketId(saved.getId());
        log.info("AI 转人工：conversationId={}, ticketId={}, trigger={}, reason={}, status={}, agentId={}",
                conversation.getId(), saved.getId(), triggerType, reason, saved.getStatus(), saved.getAgentId());
        return saved;
    }

    private Map<String, Object> handoffResult(Long conversationId, String answer, Map<String, Object> handoff) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conversationId);
        result.put("intent", "handoff");
        result.put("answer", answer);
        result.put("products", new ArrayList<>());
        result.put("sources", new ArrayList<>());
        result.put("toolCalls", new ArrayList<>());
        result.put("route", "HANDOFF");
        result.put("handler", "handoffToHuman");
        result.put("mode", "handoff");
        result.put("handoff", handoff);
        return result;
    }

    private Map<String, Object> handoffInfo(AiHandoffTicket ticket) {
        LocalDateTime cutoff = heartbeatCutoff();
        int queue = 0;
        int position = 0;
        int ahead = 0;
        boolean waiting = "WAITING".equals(ticket.getStatus());
        if (waiting) {
            ahead = ticket.getStoreId() != null
                    ? ticketMapper.countWaitingBeforeStore(ticket.getId(), ticket.getStoreId())
                    : ticketMapper.countWaitingBefore(ticket.getId());
            queue = ahead + 1;
            position = queue;
        }
        int online = countOnlineForStore(ticket.getStoreId());
        int available = countAvailableForStore(ticket.getStoreId());
        boolean allBusy = waiting && online > 0 && available == 0;
        Integer estimatedWaitMinutes = null;
        if (waiting && online > 0) {
            int slots = Math.max(1, available);
            estimatedWaitMinutes = Math.max(1, (int) Math.ceil((ahead + 1) * 2.0 / slots));
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ticketId", ticket.getId());
        map.put("status", ticket.getStatus());
        map.put("triggerType", ticket.getTriggerType());
        map.put("queuePosition", position);
        map.put("waitingAhead", ahead);
        map.put("onlineAgents", online);
        map.put("availableAgents", available);
        map.put("allBusy", allBusy);
        map.put("estimatedWaitMinutes", estimatedWaitMinutes);
        map.put("agentId", ticket.getAgentId());
        String agentName = null;
        if (ticket.getAgentId() != null) {
            HandoffAgent agent = agentMapper.getByEmployeeId(ticket.getAgentId());
            if (agent != null) {
                agentName = agent.getDisplayName();
            }
        }
        map.put("agentName", agentName);
        LocalDateTime created = ticket.getCreatedAt();
        map.put("createdAt", created == null ? null : created.format(TIME_FORMAT));
        return map;
    }

    private Map<String, Object> ratingInfo(AiHandoffTicket ticket) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ticketId", ticket.getId());
        map.put("closeReason", ticket.getCloseReason());
        map.put("closedAt", ticket.getClosedAt() == null ? null : ticket.getClosedAt().format(TIME_FORMAT));
        map.put("agentName", ticket.getAgentId() == null ? null : displayName(ticket.getAgentId()));
        map.put("auto", ticket.getCloseReason() != null && ticket.getCloseReason().contains("自动结束"));
        return map;
    }

    private Map<String, Object> handoffMeta(Map<String, Object> handoff) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("handoff", handoff);
        return meta;
    }

    private String waitingReply(AiHandoffTicket ticket) {
        if (MODE_HUMAN_ACTIVE.equals(modeOf(ticket))) {
            String agentName = ticket.getAgentId() == null ? null : displayName(ticket.getAgentId());
            return (agentName == null || agentName.trim().isEmpty()
                    ? "人工客服" : "人工客服（" + agentName.trim() + "）")
                    + "正在为你服务，请直接发送消息，客服会在当前会话回复你。";
        }
        Map<String, Object> info = handoffInfo(ticket);
        int ahead = (Integer) info.get("waitingAhead");
        int position = (Integer) info.get("queuePosition");
        int online = (Integer) info.get("onlineAgents");
        int available = (Integer) info.get("availableAgents");
        Integer eta = (Integer) info.get("estimatedWaitMinutes");
        if (online == 0) {
            return "已为你转接人工客服，当前暂无客服在线，已为你排队（第 " + position + " 位）。客服上线后会自动接入，请稍候。";
        }
        if (ahead > 0 || available == 0) {
            return "已为你转接人工客服，客服全忙，当前排在第 " + position + " 位"
                    + (ahead > 0 ? "（前方还有 " + ahead + " 位）" : "")
                    + (eta == null ? "" : "，预计等待约 " + eta + " 分钟") + "，请稍候。";
        }
        return "已为你转接人工客服，正在为你分配在线客服，请稍候…";
    }

    private Map<String, Object> wsMessage(AiMessage msg) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", msg.getId());
        map.put("conversationId", msg.getConversationId());
        map.put("role", msg.getRole());
        map.put("senderId", msg.getSenderId());
        map.put("content", msg.getContent());
        map.put("sourcesJson", msg.getSourcesJson());
        map.put("metaJson", msg.getMetaJson());
        map.put("createdAt", msg.getCreatedAt() == null ? null : msg.getCreatedAt().format(TIME_FORMAT));
        return map;
    }

    private void pushMessage(AiHandoffTicket ticket, AiMessage msg) {
        if (ticket == null || msg == null) {
            return;
        }
        Map<String, Object> data = single("ticketId", ticket.getId());
        data.put("message", wsMessage(msg));
        HandoffWebSocketHub.sendToUser(ticket.getUserId(), "HANDOFF_MESSAGE", data);
        if (ticket.getAgentId() != null) {
            HandoffWebSocketHub.sendToAgent(ticket.getAgentId(), "HANDOFF_MESSAGE", data);
        }
    }

    private void pushHandoffUpdate(AiHandoffTicket ticket) {
        if (ticket == null) {
            return;
        }
        Map<String, Object> data = single("ticketId", ticket.getId());
        data.put("handoff", handoffInfo(ticket));
        HandoffWebSocketHub.sendToUser(ticket.getUserId(), "HANDOFF_UPDATE", data);
    }

    private void pushClosed(AiHandoffTicket ticket, String reason, boolean auto, boolean ratingRequired) {
        if (ticket == null) {
            return;
        }
        Map<String, Object> data = single("ticketId", ticket.getId());
        data.put("reason", reason);
        data.put("auto", auto);
        data.put("ratingRequired", ratingRequired);
        data.put("closedAt", LocalDateTime.now().format(TIME_FORMAT));
        HandoffWebSocketHub.sendToUser(ticket.getUserId(), "HANDOFF_CLOSED", data);
    }

    private void notifyQueueChanged() {
        LocalDateTime cutoff = heartbeatCutoff();
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("waitingCount", ticketMapper.countWaiting());
        stats.put("onlineAgents", agentMapper.countOnline(cutoff));
        stats.put("availableAgents", agentMapper.countAvailable(MAX_TICKETS, cutoff));
        HandoffWebSocketHub.sendToAllAgents("QUEUE_UPDATE", stats);
        List<AiHandoffTicket> waiting = ticketMapper.listWaiting();
        for (AiHandoffTicket ticket : waiting) {
            pushHandoffUpdate(ticket);
        }
    }

    private Map<String, Object> single(String key, Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    private String displayName(Long employeeId) {
        if (employeeId == null) {
            return "人工客服";
        }
        HandoffAgent agent = agentMapper.getByEmployeeId(employeeId);
        if (agent != null && agent.getDisplayName() != null && !agent.getDisplayName().trim().isEmpty()) {
            return agent.getDisplayName().trim();
        }
        Employee employee = employeeMapper.getById(employeeId);
        if (employee != null) {
            String name = employee.getName() != null && !employee.getName().trim().isEmpty()
                    ? employee.getName().trim() : employee.getUsername();
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        }
        return "人工客服";
    }

    private String modeOf(AiHandoffTicket ticket) {
        return "ACTIVE".equals(ticket.getStatus()) ? MODE_HUMAN_ACTIVE : MODE_HUMAN_WAITING;
    }

    private AiMessage insertMessage(Long conversationId, String role, String content, Map<String, Object> meta) {
        return insertMessage(conversationId, role, null, content, meta);
    }

    private AiMessage insertMessage(Long conversationId, String role, Long senderId,
                                    String content, Map<String, Object> meta) {
        AiMessage msg = AiMessage.builder()
                .conversationId(conversationId)
                .role(role)
                .senderId(senderId)
                .content(content)
                .metaJson(meta == null ? null : toJson(meta))
                .createdAt(LocalDateTime.now())
                .build();
        aiMapper.insertMessage(msg);
        return msg;
    }

    private AiMessage insertAndPush(AiHandoffTicket ticket, String role, String content, Map<String, Object> meta) {
        AiMessage msg = insertMessage(ticket.getConversationId(), role, null, content, meta);
        pushMessage(ticket, msg);
        return msg;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("转人工 meta 序列化失败: {}", e.getMessage());
            return "{}";
        }
    }

    private AiConversation loadOwnedConversation(Long userId, Long conversationId) {
        if (userId == null || conversationId == null) {
            return null;
        }
        return aiMapper.getConversationAnyStore(conversationId, userId);
    }

    private String safeText(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }

    private LocalDateTime heartbeatCutoff() {
        return LocalDateTime.now().minusSeconds(HEARTBEAT_TIMEOUT_SECONDS);
    }
}
