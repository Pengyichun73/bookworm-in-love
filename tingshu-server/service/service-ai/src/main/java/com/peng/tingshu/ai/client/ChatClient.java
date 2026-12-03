package com.peng.tingshu.ai.client;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.peng.tingshu.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * Magpie 本地网关（OpenAI 兼容 chat/completions）。
 */
@Slf4j
@Component
public class ChatClient {

    private final AiProperties properties;
    private final HttpClient httpClient;
    private final com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics;

    public ChatClient(AiProperties properties, com.peng.tingshu.ai.service.AiKnowledgeMetrics metrics) {
        this.properties = properties;
        this.metrics = metrics;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean isConfigured() {
        return properties.isChatConfigured();
    }

    public String chat(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            return null;
        }
        AiProperties.Chat config = properties.getChat();

        JSONArray messages = new JSONArray();
        messages.add(message("system", systemPrompt));
        messages.add(message("user", userPrompt));

        JSONObject body = new JSONObject();
        body.put("model", config.getModel());
        body.put("messages", messages);
        body.put("max_tokens", config.getMaxTokens());
        body.put("temperature", 0.2);
        body.put("stream", false);

        metrics.attempted("chat");
        boolean usageRecorded = false;
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(config.getBaseUrl() + "/chat/completions"))
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds() == null ? 30 : config.getTimeoutSeconds()))
                    .header("Content-Type", "application/json")
                    .header(com.peng.tingshu.common.trace.TraceContext.HEADER, com.peng.tingshu.common.trace.TraceContext.ensureId())
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8));
            if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + config.getApiKey());
            }
            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                log.warn("模型网关返回异常, status={}", response.statusCode());
                return null;
            }
            JSONObject json = JSON.parseObject(response.body());
            JSONObject usage = json == null ? null : json.getJSONObject("usage");
            metrics.usage("chat", usage == null ? null : usage.getLong("prompt_tokens"), usage == null ? null : usage.getLong("completion_tokens"));
            usageRecorded = true;
            JSONArray choices = json.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) {
                return null;
            }
            JSONObject message = choices.getJSONObject(0).getJSONObject("message");
            return message == null ? null : message.getString("content");
        } catch (Exception e) {
            log.warn("模型网关调用失败", e);
            return null;
        } finally {
            if (!usageRecorded) metrics.usage("chat", null, null);
        }
    }

    public List<String> classify(String prompt) {
        String result = chat("你是一个意图分类器，只输出一个英文标签，不要解释。", prompt);
        return result == null ? List.of() : List.of(result.trim());
    }

    private JSONObject message(String role, String content) {
        JSONObject message = new JSONObject();
        message.put("role", role);
        message.put("content", content);
        return message;
    }
}
