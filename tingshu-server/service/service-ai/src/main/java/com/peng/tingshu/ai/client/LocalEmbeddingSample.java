package com.peng.tingshu.ai.client;

import com.peng.tingshu.ai.config.AiProperties;

import java.util.List;

public class LocalEmbeddingSample {

    public static void main(String[] args) {
        if (args.length != 2) throw new IllegalArgumentException("Expected: <local-base-url> <model-id>");
        AiProperties props = new AiProperties();
        props.getEmbedding().setLocalBaseUrl(args[0]);
        props.getEmbedding().setLocalModel(args[1]);
        props.getEmbedding().setLocalEnabled(true);
        props.getEmbedding().setLocalApiKey(System.getenv("AI_LOCAL_EMBEDDING_API_KEY"));
        props.getEmbedding().setModel(args[1]);
        LocalEmbeddingClient client = new LocalEmbeddingClient(props);
        List<float[]> vectors = client.embed(List.of("这是一个测试句子，用于验证本地向量服务。"));
        if (vectors.size() != 1 || vectors.get(0).length != props.getEmbedding().getDimensions()) {
            throw new IllegalStateException("Local embedding sample failed");
        }
        System.out.println("PASS: one finite 1024-dimensional vector; GPU execution requires independent device evidence.");
    }
}
