package com.peng.tingshu.live.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "live.websocket")
public class LiveChatProperties {

    private Integer heartbeatTimeoutSeconds = 90;
    private Integer maxMessageLength = 200;
    private Integer rateLimitSeconds = 1;
}
