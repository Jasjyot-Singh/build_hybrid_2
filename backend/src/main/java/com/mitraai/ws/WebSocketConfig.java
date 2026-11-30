package com.mitraai.ws;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final PendantWebSocketHandler pendantWebSocketHandler;

    public WebSocketConfig(PendantWebSocketHandler pendantWebSocketHandler) {
        this.pendantWebSocketHandler = pendantWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(pendantWebSocketHandler, "/ws/pendant/{patientId}", "/ws/caregiver/{patientId}")
                .setAllowedOrigins("*");
    }
}

