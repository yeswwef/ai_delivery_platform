package com.sky.server;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.websocket.OnClose;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * WebSocket服务端
 * 用于向客户端推送订单消息、催单消息等
 */
@Component
@ServerEndpoint("/ws/{sid}")
@Slf4j
public class WebSocketServer {

    // 存放所有连接的客户端会话
    private static final CopyOnWriteArraySet<Session> sessionSet = new CopyOnWriteArraySet<>();

    // 会话Map：key=客户端id，value=会话
    private static final Map<String, Session> sessionMap = new HashMap<>();

    /**
     * 连接建立成功
     */
    @OnOpen
    public void onOpen(Session session, @PathParam("sid") String sid) {
        log.info("客户端：{} 建立连接", sid);
        sessionSet.add(session);
        sessionMap.put(sid, session);
    }

    /**
     * 连接关闭
     */
    @OnClose
    public void onClose(Session session, @PathParam("sid") String sid) {
        log.info("客户端：{} 断开连接", sid);
        sessionSet.remove(session);
        sessionMap.remove(sid);
    }

    /**
     * 收到客户端消息
     */
    @OnMessage
    public void onMessage(String message, @PathParam("sid") String sid) {
        log.info("收到客户端消息：{}", message);
    }

    /**
     * 【核心方法】向所有客户端发送消息
     */
    public void sendToAllClient(String message) {
        Collection<Session> sessions = sessionSet;
        for (Session session : sessions) {
            try {
                // 服务器向客户端发送消息
                session.getBasicRemote().sendText(message);
                log.info("WebSocket 推送消息成功：{}", message);
            } catch (Exception e) {
                log.error("WebSocket 推送消息失败：{}", e.getMessage());
            }
        }
    }
}