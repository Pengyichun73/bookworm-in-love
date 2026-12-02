package com.peng.tingshu.live.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Data
@Configuration
@ConfigurationProperties(prefix = "live.css")
public class LiveCssProperties {

    private String secretId;
    private String secretKey;
    private String pushDomain;
    private String playDomain;
    private String pushKey;
    private String region = "ap-chongqing";
    private String appName = "live";
    private Integer expireSeconds = 7200;

    public boolean isConfigured() {
        return StringUtils.hasText(secretId)
                && StringUtils.hasText(secretKey)
                && StringUtils.hasText(pushDomain)
                && StringUtils.hasText(pushKey);
    }
}
