package com.sky.rider.websocket;

import com.alibaba.fastjson.JSON;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 骑手端 WebSocket：/ws/rider/{riderId}
 * 仅做通知（新任务/催单），实际数据仍由 HTTP 接口拉取。
 */
@Component
@ServerEndpoint("/ws/rider/{riderId}")
@Slf4j
public class RiderWebSocketServer {

    private static final Map<Long, Session> SESSIONS = new ConcurrentHashMap<>();

    @OnOpen
    public void onOpen(Session session, @PathParam("riderId") Long riderId) {
        SESSIONS.put(riderId, session);
        log.info("骑手 WebSocket 连接建立 riderId={}", riderId);
    }

    @OnClose
    public void onClose(Session session, @PathParam("riderId") Long riderId) {
        SESSIONS.remove(riderId, session);
        log.info("骑手 WebSocket 断开 riderId={}", riderId);
    }

    @OnMessage
    public void onMessage(String message, @PathParam("riderId") Long riderId) {
        log.debug("骑手 WebSocket 收到消息 riderId={} msg={}", riderId, message);
    }

    public void sendToRider(Long riderId, Map<String, Object> payload) {
        if (riderId == null) {
            return;
        }
        Session session = SESSIONS.get(riderId);
        if (session == null) {
            return;
        }
        try {
            if (session.isOpen()) {
                session.getBasicRemote().sendText(JSON.toJSONString(payload));
            }
        } catch (Exception e) {
            log.warn("骑手 WebSocket 推送失败 riderId={} err={}", riderId, e.getMessage());
        }
    }
}
