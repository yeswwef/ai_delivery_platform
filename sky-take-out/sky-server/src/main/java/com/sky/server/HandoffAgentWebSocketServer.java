package com.sky.server;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.websocket.CloseReason;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;

@Slf4j
@Component
@ServerEndpoint("/ws/handoff/agent/{employeeId}")
public class HandoffAgentWebSocketServer {

    @OnOpen
    public void onOpen(Session session, @PathParam("employeeId") Long pathEmployeeId) {
        Long employeeId = HandoffWebSocketHub.verifyAgent(session, pathEmployeeId);
        if (employeeId == null) {
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "unauthorized"));
            } catch (Exception ignored) {
            }
            return;
        }
        HandoffWebSocketHub.registerAgent(employeeId, session);
    }

    @OnClose
    public void onClose(Session session, @PathParam("employeeId") Long pathEmployeeId) {
        HandoffWebSocketHub.unregisterAgent(pathEmployeeId, session);
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        if ("ping".equalsIgnoreCase(message)) {
            try {
                session.getBasicRemote().sendText("{\"type\":\"PONG\"}");
            } catch (Exception ignored) {
            }
        }
    }

    @OnError
    public void onError(Session session, Throwable error, @PathParam("employeeId") Long pathEmployeeId) {
        HandoffWebSocketHub.unregisterAgent(pathEmployeeId, session);
    }
}
