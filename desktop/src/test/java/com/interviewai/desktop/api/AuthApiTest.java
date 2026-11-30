package com.interviewai.desktop.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthApiTest {

    private static final String TOKEN = "synthetic-bearer-token";
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> cookie = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private HttpServer server;
    private HttpClient http;
    private ApiClient client;
    private AuthApi auth;

    @TempDir Path temp;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/auth/login", exchange -> reply(exchange, 200, loginJson()));
        server.createContext("/api/v1/auth/logout", exchange -> reply(exchange, status.get(), "{}"));
        server.createContext("/api/v1/test", exchange -> reply(exchange, status.get(), "{}"));
        server.start();
        http = HttpClient.newHttpClient();
        client = new ApiClient(origin(server), http);
        auth = new AuthApi(client);
    }

    @AfterEach
    void stopServer() {
        http.close();
        server.stop(0);
    }

    @Test
    void loginReadsAccountAndSendsBearerForEveryProtectedMethodAndMultipartUpload() throws Exception {
        AccountSummary account = auth.login("candidate", "example-password");
        assertEquals("Candidate", account.getUsername());
        assertNull(authorization.get());

        client.getJson("/api/v1/test");
        assertEquals("Bearer " + TOKEN, authorization.get());
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            client.writeJson(method, "/api/v1/test", Map.of(), Void.class);
            assertEquals("Bearer " + TOKEN, authorization.get(), method);
        }
        Path cv = Files.writeString(temp.resolve("cv.docx"), "synthetic CV");
        client.uploadPreferences("/api/v1/test", Map.of("context", "interview"), cv, Map.class);
        assertEquals("Bearer " + TOKEN, authorization.get());
        assertTrue(body.get().contains("synthetic CV"));
        assertNull(cookie.get());
    }

    @Test
    void forbiddenDoesNotClearCredentialsButUnauthorizedDoes() throws Exception {
        auth.login("candidate", "example-password");
        status.set(403);
        assertEquals(403, assertThrows(ApiException.class, () -> client.getJson("/api/v1/test")).getStatus());
        status.set(401);
        assertEquals(401, assertThrows(ApiException.class, () -> client.getJson("/api/v1/test")).getStatus());
        assertEquals("Bearer " + TOKEN, authorization.get());
        status.set(200);
        client.getJson("/api/v1/test");
        assertNull(authorization.get());
    }

    @Test
    void logoutSendsTheCurrentTokenAndClearsItEvenWhenRevocationFails() throws Exception {
        auth.login("candidate", "example-password");
        status.set(204);
        assertTrue(auth.logout());
        assertEquals("Bearer " + TOKEN, authorization.get());
        status.set(200);
        client.getJson("/api/v1/test");
        assertNull(authorization.get());

        auth.login("candidate", "example-password");
        status.set(503);
        assertFalse(auth.logout());
        status.set(200);
        client.getJson("/api/v1/test");
        assertNull(authorization.get());
    }

    @Test
    void aDifferentBackendStartsWithoutCredentialsAndCannotBeReachedByAnAbsoluteRoute() throws Exception {
        auth.login("candidate", "example-password");
        HttpServer nextBackend = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        nextBackend.createContext("/api/v1/test", exchange -> reply(exchange, 200, "{}"));
        nextBackend.start();
        try {
            assertThrows(IllegalArgumentException.class, () -> client.getJson(origin(nextBackend) + "/api/v1/test"));
            new ApiClient(origin(nextBackend), http).getJson("/api/v1/test");
            assertNull(authorization.get());
        } finally {
            nextBackend.stop(0);
        }
    }

    @Test
    void lateLoginCannotRestoreCredentialsAfterNavigation() throws Exception {
        CountDownLatch received = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        server.removeContext("/api/v1/auth/login");
        server.createContext("/api/v1/auth/login", exchange -> {
            received.countDown();
            try {
                if (finish.await(5, TimeUnit.SECONDS)) {
                    reply(exchange, 200, loginJson());
                } else {
                    exchange.close();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                exchange.close();
            }
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending = executor.submit(() -> auth.login("candidate", "example-password"));
            try {
                assertTrue(received.await(5, TimeUnit.SECONDS));
                auth.clearAuthentication();
            } finally {
                finish.countDown();
            }
            var error = assertThrows(ExecutionException.class, () -> pending.get(5, TimeUnit.SECONDS));
            assertInstanceOf(InterruptedException.class, error.getCause());
            client.getJson("/api/v1/test");
            assertNull(authorization.get());
        }
    }

    private String loginJson() {
        return """
                {"accessToken":"%s","tokenType":"Bearer","expiresAt":"2099-01-01T00:00:00Z",
                 "account":{"id":1,"username":"Candidate"}}
                """.formatted(TOKEN);
    }

    private URI origin(HttpServer target) {
        return URI.create("http://127.0.0.1:" + target.getAddress().getPort());
    }

    private void reply(HttpExchange exchange, int code, String response) throws IOException {
        try (exchange) {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            cookie.set(exchange.getRequestHeaders().getFirst("Cookie"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, code == 204 ? -1 : bytes.length);
            if (code != 204) {
                exchange.getResponseBody().write(bytes);
            }
        }
    }
}
