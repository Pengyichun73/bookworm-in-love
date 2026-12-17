package com.peng.tingshu.user.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Data
@ConfigurationProperties(prefix = "mcp.oauth")
public class McpOAuthProperties {
    private boolean enabled = false;
    private String issuer = "https://listen.takagihub.online/oauth";
    private String audience = "https://mcp.takagihub.online/mcp";
    private Duration accessTtl = Duration.ofMinutes(15);
    private Duration refreshTtl = Duration.ofDays(30);
    private Duration codeTtl = Duration.ofMinutes(5);
    private String privateKeyPem = "";
    private String publicKeyPem = "";
    private String consentUrl = "http://localhost:5173/mcp/consent";
}
