package com.nova.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final RobotWebSocketHandler robotWebSocketHandler;
    private final ClientWebSocketHandler clientWebSocketHandler;

    public WebSocketConfig(
            RobotWebSocketHandler robotWebSocketHandler,
            ClientWebSocketHandler clientWebSocketHandler) {
        this.robotWebSocketHandler = robotWebSocketHandler;
        this.clientWebSocketHandler = clientWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(robotWebSocketHandler, "/ws/robot").setAllowedOriginPatterns("*");
        registry.addHandler(clientWebSocketHandler, "/ws/client").setAllowedOriginPatterns("*");
    }
}
