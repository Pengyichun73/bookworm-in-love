package com.peng.tingshu.user.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.common.execption.GuiguException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class TurnstileVerifier {
    private final String secret;
    private final Set<String> hostnames;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public TurnstileVerifier(@Value("${turnstile.secret:}") String secret,
                             @Value("${turnstile.hostnames:}") String hostnames, ObjectMapper mapper) {
        this.secret = secret;
        this.hostnames = Arrays.stream(hostnames.split(",")).map(value -> value.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(value -> !value.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.mapper = mapper;
        log.info("Turnstile 配置：secretConfigured={}，allowedHostnames={}", !secret.isBlank(), this.hostnames);
    }

    public void verify(String token, String action) {
        if (secret.isBlank() || hostnames.isEmpty()) {
            log.warn("Turnstile 校验拒绝：reason=missing_configuration");
            throw new GuiguException(503, "人机验证尚未配置，请联系管理员");
        }
        if (token == null || token.isBlank() || token.length() > 2048) {
            log.warn("Turnstile 校验拒绝：reason=missing_or_invalid_token，action={}", action);
            throw new GuiguException(403, "请重新完成人机验证");
        }
        try {
            String body = "secret=" + URLEncoder.encode(secret, StandardCharsets.UTF_8)
                    + "&response=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Turnstile 校验拒绝：reason=provider_http_status，status={}", response.statusCode());
                throw new GuiguException(403, "人机验证暂不可用，请重试");
            }
            JsonNode result = mapper.readTree(response.body());
            String reportedAction = safeLabel(result.path("action").asText());
            String reportedHostname = safeLabel(result.path("hostname").asText().toLowerCase(java.util.Locale.ROOT));
            if (!result.path("success").asBoolean(false)) {
                String codes = java.util.stream.StreamSupport.stream(result.path("error-codes").spliterator(), false)
                        .map(JsonNode::asText).filter(value -> value.matches("[a-z0-9-]{1,80}")).limit(5).collect(Collectors.joining(","));
                log.warn("Turnstile 校验拒绝：reason=provider_rejected，action={}，errorCodes={}", action, codes);
                if (codes.contains("timeout-or-duplicate")) throw new GuiguException(403, "人机验证已过期或已使用，请重新验证");
                throw new GuiguException(403, "人机验证未通过，请重新验证");
            }
            if (!action.equals(result.path("action").asText())) {
                log.warn("Turnstile 校验拒绝：reason=action_mismatch，expected={}，reported={}", action, reportedAction);
                throw new GuiguException(403, "人机验证场景不匹配，请刷新页面重新验证");
            }
            if (!hostnames.contains(result.path("hostname").asText().toLowerCase(java.util.Locale.ROOT))) {
                log.warn("Turnstile 校验拒绝：reason=hostname_mismatch，reportedHostname={}，action={}", reportedHostname, action);
                throw new GuiguException(403, "人机验证站点校验失败，请刷新后重试或联系管理员");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            log.warn("Turnstile 校验中断：reason=interrupted");
            throw new GuiguException(403, "人机验证中断，请重试");
        } catch (GuiguException failure) {
            throw failure;
        } catch (Exception failure) {
            log.warn("Turnstile 校验暂不可用：reason=transport_or_response，failureType={}", failure.getClass().getSimpleName());
            throw new GuiguException(403, "人机验证暂不可用，请重试");
        }
    }

    private String safeLabel(String value) {
        return value.matches("[a-zA-Z0-9._-]{1,253}") ? value : "unavailable";
    }
}
