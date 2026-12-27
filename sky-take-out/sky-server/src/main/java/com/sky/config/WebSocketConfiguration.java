package com.sky.config;

import com.sky.properties.JwtProperties;
import com.sky.server.HandoffWebSocketHub;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.server.standard.ServerEndpointExporter;

/**
 * WebSocket配置类，用于注册WebSocket的Bean
 */
@Configuration
public class WebSocketConfiguration {

    @Autowired
    private JwtProperties jwtProperties;

    @PostConstruct
    public void initHandoffWebSocketSecrets() {
        HandoffWebSocketHub.init(jwtProperties.getUserSecretKey(), jwtProperties.getAdminSecretKey());
    }

    @Bean
    public ServerEndpointExporter serverEndpointExporter() {
        return new ServerEndpointExporter();
    }

}
