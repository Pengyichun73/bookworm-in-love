package com.peng.tingshu.common.trace;

import java.util.regex.Pattern;

public final class LogRedactor {
    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)((?:token|refreshToken|accessToken|authorization|api[-_]?key|secret[-_]?(?:key|id)|vodSessionKey|appSecret|password|openId|wxOpenId|phone|mobile|pushUrl)[\"']?\\s*[:=]\\s*)(?:\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|[^\\s,;\"'}]+)");
    private static final Pattern BEARER = Pattern.compile("(?i)Bearer\\s+[^\\s,\\\"']+");
    private static final Pattern JWT = Pattern.compile("eyJ[a-zA-Z0-9_-]+\\.[a-zA-Z0-9_-]+\\.[a-zA-Z0-9_-]+");
    private static final Pattern LIVE_URL = Pattern.compile("(?i)(?:webrtc|rtmp)://[^\\s\\\"']+");
    private static final Pattern SIGNATURE = Pattern.compile("(?i)(txSecret=)[^&\\s\\\"']+");

    private LogRedactor() { }

    public static String redact(String text) {
        if (text == null) return null;
        String value = BEARER.matcher(text).replaceAll("Bearer [REDACTED]");
        value = CREDENTIAL.matcher(value).replaceAll("$1[REDACTED]");
        value = JWT.matcher(value).replaceAll("[REDACTED_JWT]");
        value = LIVE_URL.matcher(value).replaceAll("[REDACTED_LIVE_URL]");
        value = SIGNATURE.matcher(value).replaceAll("$1[REDACTED]");
        return value.length() > 16000 ? value.substring(0, 16000) : value;
    }
}
