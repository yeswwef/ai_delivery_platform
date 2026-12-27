package com.sky.server;

import com.alibaba.fastjson.JSON;
import com.sky.constant.JwtClaimsConstant;
import com.sky.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.websocket.Session;
import lombok.extern.slf4j.Slf4j;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 人工客服 WebSocket 连接表与主动消息推送。
 */
@Slf4j
public final class HandoffWebSocketHub {

    private static volatile String userSecret;
    private static volatile String adminSecret;

    private static final Map<Long, Set<Session>> USER_SESSIONS = new ConcurrentHashMap<>();
    private static final Map<Long, Set<Session>> AGENT_SESSIONS = new ConcurrentHashMap<>();

    private HandoffWebSocketHub() {
    }

    public static void init(String userSecretKey, String adminSecretKey) {
        userSecret = userSecretKey;
        adminSecret = adminSecretKey;
    }

    private static String queryToken(Session session) {
        String query = session == null ? null : session.getQueryString();
        if (query == null || query.isEmpty()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0 && "token".equals(pair.substring(0, idx))) {
                try {
                    return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    public static Long verifyUser(Session session, Long pathUserId) {
        try {
            String token = queryToken(session);
            if (token == null || userSecret == null) {
                return null;
            }
            Claims claims = JwtUtil.parseJWT(userSecret, token);
            Object value = claims.get(JwtClaimsConstant.USER_ID);
            if (value == null) {
                return null;
            }
            Long userId = Long.valueOf(String.valueOf(value));
            return userId.equals(pathUserId) ? userId : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static Long verifyAgent(Session session, Long pathEmployeeId) {
        try {
            String token = queryToken(session);
            if (token == null || adminSecret == null) {
                return null;
            }
            Claims claims = JwtUtil.parseJWT(adminSecret, token);
            Object id = claims.get(JwtClaimsConstant.EMP_ID);
            Object role = claims.get(JwtClaimsConstant.ROLE);
            if (id == null || role == null || !"PLATFORM_ADMIN".equals(String.valueOf(role))) {
                return null;
            }
            Long employeeId = Long.valueOf(String.valueOf(id));
            return employeeId.equals(pathEmployeeId) ? employeeId : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static void registerUser(Long userId, Session session) {
        USER_SESSIONS.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet()).add(session);
    }

    public static void unregisterUser(Long userId, Session session) {
        Set<Session> sessions = USER_SESSIONS.get(userId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                USER_SESSIONS.remove(userId, sessions);
            }
        }
    }

    public static void registerAgent(Long employeeId, Session session) {
        AGENT_SESSIONS.computeIfAbsent(employeeId, k -> ConcurrentHashMap.newKeySet()).add(session);
    }

    public static void unregisterAgent(Long employeeId, Session session) {
        Set<Session> sessions = AGENT_SESSIONS.get(employeeId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                AGENT_SESSIONS.remove(employeeId, sessions);
            }
        }
    }

    public static void sendToUser(Long userId, String type, Map<String, Object> data) {
        if (userId == null) {
            return;
        }
        send(USER_SESSIONS.get(userId), type, data);
    }

    public static void sendToAgent(Long employeeId, String type, Map<String, Object> data) {
        if (employeeId == null) {
            return;
        }
        send(AGENT_SESSIONS.get(employeeId), type, data);
    }

    public static void sendToAllAgents(String type, Map<String, Object> data) {
        for (Map.Entry<Long, Set<Session>> entry : AGENT_SESSIONS.entrySet()) {
            send(entry.getValue(), type, data);
        }
    }

    private static void send(Set<Session> sessions, String type, Map<String, Object> data) {
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        if (data != null) {
            payload.putAll(data);
        }
        String json = JSON.toJSONString(payload);
        for (Session session : sessions) {
            if (session == null || !session.isOpen()) {
                continue;
            }
            try {
                synchronized (session) {
                    session.getBasicRemote().sendText(json);
                }
            } catch (Exception e) {
                log.debug("handoff ws send failed: type={}, err={}", type, e.getMessage());
            }
        }
    }
}
