package com.peng.tingshu.user.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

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
    /** 预注册 MCP 客户端；列表为空时拒绝 OAuth 授权。 */
    private List<McpClient> clients = new ArrayList<>();

    @Data
    public static class McpClient {
        private String clientId = "";
        private String name = "";
        private String clientSecret = "";
        private List<String> redirectUris = new ArrayList<>();
    }
}
