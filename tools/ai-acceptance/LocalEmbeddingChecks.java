import com.peng.tingshu.ai.client.LocalEmbeddingClient;
import com.peng.tingshu.ai.config.AiProperties;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class LocalEmbeddingChecks {
    public static void main(String[] args) throws Exception {
        AiProperties properties = new AiProperties();
        properties.getEmbedding().setModel("remote-model");
        properties.getEmbedding().setLocalModel("BAAI/bge-large-zh-v1.5");
        properties.getEmbedding().setLocalBaseUrl("http://127.0.0.1");
        properties.getEmbedding().setLocalEnabled(true);
        properties.getEmbedding().setLocalCollection(properties.getQdrant().getCollection());
        require(!properties.isLocalEmbeddingConfigured(), "Different models must not share collection");
        properties.getEmbedding().setLocalCollection("isolated-local-test");
        properties.getEmbedding().setModel("local-model");
        AtomicReference<String> response = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/embeddings", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try {
            properties.getEmbedding().setLocalBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/");
            LocalEmbeddingClient client = new LocalEmbeddingClient(properties);
            String first = "[1," + "2,".repeat(1022) + "2]";
            String second = "[3," + "4,".repeat(1022) + "4]";
            response.set("{\"data\":[{\"index\":1,\"embedding\":" + second + "},{\"index\":0,\"embedding\":" + first + "}]}");
            var vectors = client.embed(List.of("first", "second"));
            require(vectors.size() == 2 && vectors.get(0)[0] == 1 && vectors.get(1)[0] == 3, "Restore index order");
            response.set("{\"data\":[{\"index\":0,\"embedding\":" + first + "},{\"index\":0,\"embedding\":" + second + "}]}");
            require(client.embed(List.of("first", "second")).isEmpty(), "Reject duplicate indices");
            response.set("{\"data\":[{\"index\":0,\"embedding\":[1]}]}");
            require(client.embed(List.of("first")).isEmpty(), "Reject wrong dimensions");
            response.set("{\"data\":[{\"index\":0,\"embedding\":" + first.replaceFirst("1,", "1e100,") + "}]}");
            require(client.embed(List.of("first")).isEmpty(), "Reject non-finite floats");
            response.set("{\"data\":[{\"index\":0,\"embedding\":" + first.replaceFirst("1,", "null,") + "}]}");
            require(client.embed(List.of("first")).isEmpty(), "Reject null values");
            System.out.println("PASS: 6 local embedding safety checks");
        } finally {
            server.stop(0);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
