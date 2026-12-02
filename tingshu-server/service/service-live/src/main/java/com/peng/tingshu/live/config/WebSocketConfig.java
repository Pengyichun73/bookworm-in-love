package com.peng.tingshu.live.config;

import com.peng.tingshu.live.chat.LiveChatWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final LiveChatWebSocketHandler liveChatWebSocketHandler;

    public WebSocketConfig(LiveChatWebSocketHandler liveChatWebSocketHandler) {
        this.liveChatWebSocketHandler = liveChatWebSocketHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(liveChatWebSocketHandler, "/api/websocket/{roomId}")
                .setAllowedOriginPatterns("*");
    }
}
