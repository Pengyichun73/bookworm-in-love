package com.peng.tingshu.user.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@Data
@ConfigurationProperties(prefix = "auth.oauth")
public class WebOAuthProperties {

    private String frontendCallbackUrl = "http://localhost:5173/auth/callback";
    private Wechat wechat = new Wechat();
    private Qq qq = new Qq();

    public boolean isWechatConfigured() {
        return wechat != null
                && StringUtils.hasText(wechat.getAppId())
                && StringUtils.hasText(wechat.getAppSecret())
                && StringUtils.hasText(wechat.getRedirectUri());
    }

    public boolean isQqConfigured() {
        return qq != null
                && StringUtils.hasText(qq.getAppId())
                && StringUtils.hasText(qq.getAppKey())
                && StringUtils.hasText(qq.getRedirectUri());
    }

    @Data
    public static class Wechat {
        private String appId;
        private String appSecret;
        private String redirectUri;
    }

    @Data
    public static class Qq {
        private String appId;
        private String appKey;
        private String redirectUri;
    }
}
