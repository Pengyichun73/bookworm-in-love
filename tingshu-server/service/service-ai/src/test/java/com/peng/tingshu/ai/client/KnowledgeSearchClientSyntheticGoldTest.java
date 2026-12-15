package com.peng.tingshu.ai.client;

import com.peng.tingshu.ai.config.KnowledgeRetrievalProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeSearchClientSyntheticGoldTest {
    @Test
    void returnsOnlyWellFormedUniqueCandidateIdsAndAppliesTrackScope() throws IOException {
        var body = new AtomicReference<String>();
        var server = server(exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, """
                    {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[{"_id":"101"},{"_id":"202"}]}}
                    """);
        });
        try {
            var client = new KnowledgeSearchClient(configuration(server));

            var ids = client.search("合成交接流程", 8, 77L);

            assertEquals(List.of(101L, 202L), ids);
            assertTrue(body.get().contains("\"source_id\":77"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsTimedOutPartialSearchInsteadOfReturningCandidates() throws IOException {
        var server = server(exchange -> respond(exchange, 200, """
                {"timed_out":true,"_shards":{"failed":0},"hits":{"hits":[{"_id":"101"}]}}
                """));
        try {
            var client = new KnowledgeSearchClient(configuration(server));

            var failure = assertThrows(DependencyFailure.class, () -> client.search("合成查询", 4, null));

            assertEquals("bm25_search_incomplete", failure.code());
            assertTrue(failure.retryable());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsMalformedCandidateIdsAndResponseShape() throws IOException {
        var server = server(exchange -> respond(exchange, 200, """
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[{"_id":"0"}]}}
                """));
        try {
            var client = new KnowledgeSearchClient(configuration(server));

            var failure = assertThrows(DependencyFailure.class, () -> client.search("合成查询", 4, null));

            assertEquals("bm25_response_contract", failure.code());
            assertTrue(!failure.retryable());
        } finally {
            server.stop(0);
        }
    }

    private static KnowledgeRetrievalProperties configuration(HttpServer server) {
        var config = new KnowledgeRetrievalProperties();
        config.getBm25().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        config.getBm25().setTimeoutSeconds(2);
        return config;
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/bookworm-kb-bm25-v1/_search", handler);
        server.start();
        return server;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String value) throws IOException {
        byte[] body = value.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
