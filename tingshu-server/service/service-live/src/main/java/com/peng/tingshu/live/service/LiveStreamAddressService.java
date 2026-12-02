package com.peng.tingshu.live.service;

import com.peng.tingshu.live.config.LiveCssProperties;
import lombok.Getter;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

/**
 * 腾讯云直播推拉流地址签名。
 * 未配置推流域名或推流 Key 时返回 null 地址，由上层标记 cssConfigured=false。
 */
@Service
public class LiveStreamAddressService {

    private final LiveCssProperties properties;

    public LiveStreamAddressService(LiveCssProperties properties) {
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.isConfigured();
    }

    public LiveStreamAddress build(String streamName, long expireAtSeconds) {
        if (!properties.isConfigured() || !StringUtils.hasText(streamName)) {
            return new LiveStreamAddress(null, null);
        }

        String txSecret = DigestUtils.md5DigestAsHex(
                (properties.getPushKey() + streamName + Long.toHexString(expireAtSeconds))
                        .getBytes(StandardCharsets.UTF_8)
        );
        String query = "?txSecret=" + txSecret + "&txTime=" + Long.toHexString(expireAtSeconds);

        String pushUrl = "webrtc://" + properties.getPushDomain() + "/" + properties.getAppName()
                + "/" + streamName + query;

        String playUrl = null;
        if (StringUtils.hasText(properties.getPlayDomain())) {
            playUrl = "webrtc://" + properties.getPlayDomain() + "/" + properties.getAppName()
                    + "/" + streamName + query;
        }
        return new LiveStreamAddress(pushUrl, playUrl);
    }

    @Getter
    public static class LiveStreamAddress {
        private final String pushUrl;
        private final String playUrl;

        public LiveStreamAddress(String pushUrl, String playUrl) {
            this.pushUrl = pushUrl;
            this.playUrl = playUrl;
        }
    }
}
