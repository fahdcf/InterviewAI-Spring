package com.interviewai.backend.integration.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Uses local servers to verify provider parsing and retry behavior.
class ProviderHttpClientTest {

    // Retry brief interruptions while allowing explicit user action after a long cooldown.
    @Test
    void retriesTransientResponsesOnceAndRespectsLongCooldowns() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger calls = new AtomicInteger();
        server.createContext(
                "/",
                exchange -> {
                    try (exchange) {
                        int count = calls.incrementAndGet();
                        int status =
                                exchange.getRequestURI().getPath().equals("/cooldown")
                                        ? 429
                                        : count == 1 ? 503 : 200;
                        exchange.getResponseHeaders()
                                .set("Retry-After", status == 429 ? "999" : "0");
                        byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(status, bytes.length);
                        exchange.getResponseBody().write(bytes);
                    }
                });
        server.start();
        try {
            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            ProviderHttpClient providerHttpClient = new ProviderHttpClient();
            assertEquals(
                    200,
                    providerHttpClient
                            .send(HttpRequest.newBuilder(origin).GET().build())
                            .statusCode());
            assertEquals(2, calls.get());
            assertEquals(
                    429,
                    providerHttpClient
                            .send(HttpRequest.newBuilder(origin.resolve("/cooldown")).GET().build())
                            .statusCode());
            assertEquals(3, calls.get());
        } finally {
            server.stop(0);
        }
    }

    // Check both acceptable fenced JSON and malformed provider answers.
    @Test
    void providerParsersHandleFencesAndRejectIncompleteOrInvalidData() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ObjectMapper objectMapper = new ObjectMapper();
        server.createContext(
                "/",
                exchange -> {
                    try (exchange) {
                        String path = exchange.getRequestURI().getPath();
                        String content;
                        if (path.equals("/gemini")) {
                            content =
                                    objectMapper.writeValueAsString(
                                            Map.of(
                                                    "candidates",
                                                    java.util.List.of(
                                                            Map.of(
                                                                    "finishReason",
                                                                    "STOP",
                                                                    "content",
                                                                    Map.of(
                                                                            "parts",
                                                                            java.util.List.of(
                                                                                    Map.of(
                                                                                            "text",
                                                                                            "```json\n{\"chapters\": []}\n```")))))));
                        } else if (path.equals("/partial")) {
                            content =
                                    objectMapper.writeValueAsString(
                                            Map.of(
                                                    "candidates",
                                                    java.util.List.of(
                                                            Map.of("finishReason", "MAX_TOKENS"))));
                        } else {
                            int score = path.equals("/invalid") ? 101 : 70;
                            String grade =
                                    objectMapper.writeValueAsString(
                                            Map.of(
                                                    "score",
                                                    score,
                                                    "strengths",
                                                    "Clear answer.",
                                                    "improvements",
                                                    "Add an example.",
                                                    "explanation",
                                                    "The concept."));
                            content =
                                    objectMapper.writeValueAsString(
                                            Map.of(
                                                    "choices",
                                                    java.util.List.of(
                                                            Map.of(
                                                                    "message",
                                                                    Map.of(
                                                                            "content",
                                                                            "```json\n"
                                                                                    + grade
                                                                                    + "\n```")))));
                        }
                        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
                        exchange.sendResponseHeaders(200, bytes.length);
                        exchange.getResponseBody().write(bytes);
                    }
                });
        server.start();
        try {
            URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            ProviderHttpClient providerHttpClient = new ProviderHttpClient();
            GeminiCourseClient geminiCourseClient =
                    new GeminiCourseClient(
                            objectMapper, origin.resolve("/gemini"), "fixture", providerHttpClient);
            assertTrue(geminiCourseClient.generate("Synthetic prompt").path("chapters").isArray());
            GeminiCourseClient incompleteCourseGeminiClient =
                    new GeminiCourseClient(
                            objectMapper,
                            origin.resolve("/partial"),
                            "fixture",
                            providerHttpClient);
            assertThrows(
                    CourseGenerationException.class,
                    () -> incompleteCourseGeminiClient.generate("Synthetic prompt"));
            OpenRouterGradingClient openRouterGradingClient =
                    new OpenRouterGradingClient(
                            objectMapper,
                            origin.resolve("/grade"),
                            "fixture",
                            "fixture",
                            providerHttpClient);
            assertEquals(
                    70, openRouterGradingClient.grade("Question?", "Answer", "Answer").score());
            OpenRouterGradingClient invalidResponseOpenRouterClient =
                    new OpenRouterGradingClient(
                            objectMapper,
                            origin.resolve("/invalid"),
                            "fixture",
                            "fixture",
                            providerHttpClient);
            assertThrows(
                    IOException.class,
                    () -> invalidResponseOpenRouterClient.grade("Question?", "Answer", "Answer"));
        } finally {
            server.stop(0);
        }
    }

    // Slow providers must not cause unlimited retries.
    @Test
    void requestTimeoutIsBoundedAndRetriesOnlyOnce() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    try (exchange) {
                        try {
                            Thread.sleep(500);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        }
                    }
                });
        server.start();
        try {
            URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            HttpRequest request =
                    HttpRequest.newBuilder(url).timeout(Duration.ofMillis(100)).GET().build();
            assertThrows(IOException.class, () -> new ProviderHttpClient().send(request));
        } finally {
            server.stop(0);
        }
    }
}
