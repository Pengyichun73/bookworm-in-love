package com.peng.tingshu.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.peng.tingshu.ai.client.ChatClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.album.client.AssistantFeignClient;
import com.peng.tingshu.album.client.PublishedTranscriptFeignClient;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.vo.album.KnowledgeSourceSnapshot;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AudioAnswerBudgetChecks {
    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) {
        List<Map<String, Object>> cues = new ArrayList<>();
        StringBuilder content = new StringBuilder("审核字幕；专辑ID=1；声音ID=7；版本=1\n");
        for (int index = 0; index < 5; index++) {
            long start = index * 1000L;
            long end = start + 1000;
            String text = List.of("窗外下着细雨", "街灯映在水面", "有人静静等待", "夜晚渐渐安静", "远处传来脚步").get(index);
            cues.add(Map.of("startMs", start, "endMs", end, "text", text));
            content.append('[').append(start).append("ms–").append(end).append("ms] ").append(text).append('\n');
        }
        var source = new KnowledgeSourceSnapshot(7L, "隔离字幕样例", content.toString(), "2026-12-14T00:00:00", true);
        var assistant = (AssistantFeignClient) Proxy.newProxyInstance(AssistantFeignClient.class.getClassLoader(),
                new Class<?>[]{AssistantFeignClient.class}, (proxy, method, arguments) -> Result.ok(List.of(source)));
        var transcripts = (PublishedTranscriptFeignClient) Proxy.newProxyInstance(PublishedTranscriptFeignClient.class.getClassLoader(),
                new Class<?>[]{PublishedTranscriptFeignClient.class}, (proxy, method, arguments) ->
                        Result.ok(Map.of("available", true, "trackId", 7L, "revisionId", 1L, "cues", cues)));
        var values = (ValueOperations<String, String>) Proxy.newProxyInstance(ValueOperations.class.getClassLoader(),
                new Class<?>[]{ValueOperations.class}, (proxy, method, arguments) -> method.getName().equals("setIfAbsent") ? Boolean.TRUE : null);
        var redis = new StringRedisTemplate() {
            @Override public ValueOperations<String, String> opsForValue() { return values; }
            @Override public <T> T execute(RedisScript<T> script, List<String> keys, Object... arguments) { return null; }
        };
        var properties = new AiProperties();
        var metrics = new AiKnowledgeMetrics(null, new KnowledgeSyncProperties()) {
            @Override public void add(String name, double amount) { }
        };
        String[] generated = {"窗外细雨与街灯构成夜景【1】【2】。\n等待与安静并存【3】【4】。\n远处传来脚步【5】。\n"};
        var chat = new ChatClient(properties, metrics) {
            @Override public boolean isConfigured() { return true; }
            @Override public String verifyClaims(String systemPrompt, String userPrompt) {
                int count = userPrompt.split("\\\"id\\\"").length - 1;
                StringBuilder claims = new StringBuilder("{\"claims\":[");
                for (int index = 1; index <= count; index++) {
                    if (index > 1) claims.append(',');
                    claims.append("{\"id\":").append(index)
                            .append(",\"supported\":true,\"reasons\":[]}");
                }
                return claims.append("]}").toString();
            }
            @Override public String stream(String system, String user, java.util.function.Consumer<String> delta) {
                delta.accept(generated[0]);
                return generated[0];
            }
        };
        var audio = new AudioContentService(assistant, transcripts, redis, new ObjectMapper(), metrics, chat, properties, true, 10000, 60);
        StringBuilder deltas = new StringBuilder();
        AiExecution.install(new AiExecution(deltas::append, null));
        com.peng.tingshu.ai.vo.ChatResponse response;
        try {
            response = audio.query("这首歌怎么样", 7L, "question", null);
        } finally {
            AiExecution.clear();
        }
        require("audio-semantic".equals(response.getRetrievalMode()), "valid bounded semantic response");
        require("ok".equals(response.getQueryStatus()), "citation budget does not break already validated response");
        require(response.getCitations().size() == 4, "at most four evidence segments");
        require(!response.getAnswer().contains("脚步") && response.getAnswer().lines().count() == 2, "over-budget clause is omitted");
        require(response.getAnswer().equals(deltas.toString()), "streamed deltas equal final bounded answer");
        generated[0] = "窗外下着细雨【1】。\n街灯映在水面【2】。\n有人静静等待【3】。\n夜晚渐渐安静【4】。\n";
        response = audio.query("这首歌怎么样", 7L, "question", null);
        require("ok".equals(response.getQueryStatus()) && response.getAnswer().lines().count() == 3, "at most three validated lines");
        System.out.println("6 isolated audio-output budget checks passed; no network, model, Redis or database used");
    }
}
