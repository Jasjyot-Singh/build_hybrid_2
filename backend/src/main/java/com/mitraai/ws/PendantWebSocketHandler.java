package com.mitraai.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class PendantWebSocketHandler extends TextWebSocketHandler {

    private final Map<String, Set<WebSocketSession>> sessionsByPatient = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;

    public PendantWebSocketHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String patientId = extractPatientId(session);
        sessionsByPatient.computeIfAbsent(patientId, k -> new CopyOnWriteArraySet<>()).add(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String patientId = extractPatientId(session);
        Set<WebSocketSession> set = sessionsByPatient.get(patientId);
        if (set != null) {
            set.remove(session);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        String patientId = extractPatientId(session);
        broadcastToPatientChannel(patientId, message.getPayload());
    }

    public void broadcastEvent(String patientId, String eventType, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "eventType", eventType,
                    "patientId", patientId,
                    "payload", payload
            ));
            broadcastToPatientChannel(patientId, json);
        } catch (Exception ignored) {
        }
    }

    private void broadcastToPatientChannel(String patientId, String json) {
        Set<WebSocketSession> set = sessionsByPatient.get(patientId);
        if (set == null) return;
        for (WebSocketSession s : set) {
            if (s.isOpen()) {
                try {
                    s.sendMessage(new TextMessage(json));
                } catch (IOException ignored) {
                }
            }
        }
    }

    private String extractPatientId(WebSocketSession session) {
        if (session.getUri() == null) return "pat_dadaji_01";
        String path = session.getUri().getPath();
        String[] parts = path.split("/");
        return parts.length > 0 ? parts[parts.length - 1] : "pat_dadaji_01";
    }
}

