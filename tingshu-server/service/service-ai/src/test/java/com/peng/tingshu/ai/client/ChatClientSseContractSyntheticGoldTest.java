package com.peng.tingshu.ai.client;

import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.service.AiKnowledgeMetrics;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class ChatClientSseContractSyntheticGoldTest {
    @Test
    void planningUsesSseAndRequiresCompleteStopAndDoneMarkers() throws IOException {
        var requestBody = new AtomicReference<String>();
        var server = server(exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, """
                    data: {"choices":[{"delta":{"content":"合成事实已核对"},"finish_reason":null}]}

                    data: {"choices":[{"delta":{},"finish_reason":"stop"}]}

                    data: {"choices":[],"usage":{"prompt_tokens":11,"completion_tokens":3}}

                    data: [DONE]

                    """);
        });
        var client = client(server);
        try {
            assertEquals("合成事实已核对", client.plan("system", "user"));
            assertTrue(requestBody.get().contains("\"stream\":true"));
            assertTrue(requestBody.get().contains("\"max_tokens\":320"));
            assertTrue(requestBody.get().contains("\"include_usage\":true"));
        } finally {
            client.close();
            server.stop(0);
        }
    }

    @Test
    void truncatedCompletionIsNotReturnedAsSuccessfulText() throws IOException {
        var server = server(exchange -> respond(exchange, """
                data: {"choices":[{"delta":{"content":"不完整的合成回答"},"finish_reason":null}]}

                data: {"choices":[{"delta":{},"finish_reason":"length"}]}

                data: [DONE]

                """));
        var client = client(server);
        try {
            assertNull(client.verifyClaims("system", "user"));
        } finally {
            client.close();
            server.stop(0);
        }
    }

    private static ChatClient client(HttpServer server) {
        var properties = new AiProperties();
        properties.getChat().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.getChat().setModel("synthetic-gold");
        properties.getChat().setTimeoutSeconds(5);
        properties.getChat().setStreamTimeoutSeconds(8);
        var metrics = mock(AiKnowledgeMetrics.class);
        return new ChatClient(properties, metrics);
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", handler);
        server.start();
        return server;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String value) throws IOException {
        byte[] body = value.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
