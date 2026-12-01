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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Uses a local HTTP fixture to verify how the desktop handles bearer credentials.
class AuthApiTest {

    private static final String TOKEN = "synthetic-bearer-token";
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> cookie = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger requests = new AtomicInteger();
    private HttpServer server;
    private HttpClient httpClient;
    private ApiClient apiClient;
    private AuthApi authApi;

    @TempDir Path temp;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/auth/login", exchange -> reply(exchange, 200, loginJson()));
        server.createContext("/api/v1/test", exchange -> reply(exchange, status.get(), "{}"));
        server.start();
        httpClient = HttpClient.newHttpClient();
        apiClient = new ApiClient(origin(server), httpClient);
        authApi = new AuthApi(apiClient);
    }

    @AfterEach
    void stopServer() {
        httpClient.close();
        server.stop(0);
    }

    // Check that the same credential covers ordinary JSON requests and CV uploads.
    @Test
    void loginReadsAccountAndSendsBearerForEveryProtectedMethodAndMultipartUpload()
            throws Exception {
        AccountSummary accountSummary = authApi.login("candidate", "example-password");
        assertEquals("Candidate", accountSummary.getUsername());
        assertNull(authorization.get());

        apiClient.getJson("/api/v1/test");
        assertEquals("Bearer " + TOKEN, authorization.get());
        for (String method : List.of("POST", "PUT", "PATCH", "DELETE")) {
            apiClient.writeJson(method, "/api/v1/test", Map.of(), Void.class);
            assertEquals("Bearer " + TOKEN, authorization.get(), method);
        }
        Path cv = Files.writeString(temp.resolve("cv.docx"), "synthetic CV");
        apiClient.uploadPreferences("/api/v1/test", Map.of("context", "interview"), cv, Map.class);
        assertEquals("Bearer " + TOKEN, authorization.get());
        assertTrue(body.get().contains("synthetic CV"));
        assertNull(cookie.get());
    }

    // A permission error should leave the current login usable.
    @Test
    void forbiddenDoesNotClearCredentialsButUnauthorizedDoes() throws Exception {
        authApi.login("candidate", "example-password");
        status.set(403);
        assertEquals(
                403,
                assertThrows(ApiException.class, () -> apiClient.getJson("/api/v1/test"))
                        .getStatus());
        status.set(401);
        assertEquals(
                401,
                assertThrows(ApiException.class, () -> apiClient.getJson("/api/v1/test"))
                        .getStatus());
        assertEquals("Bearer " + TOKEN, authorization.get());
        status.set(200);
        apiClient.getJson("/api/v1/test");
        assertNull(authorization.get());
    }

    // The sign-out action only removes the desktop's saved credential.
    @Test
    void logoutClearsTheLocalTokenWithoutAnHttpRequest() throws Exception {
        authApi.login("candidate", "example-password");
        apiClient.getJson("/api/v1/test");
        assertEquals("Bearer " + TOKEN, authorization.get());

        int requestsBeforeLogout = requests.get();
        authApi.logout();
        assertEquals(requestsBeforeLogout, requests.get());

        apiClient.getJson("/api/v1/test");
        assertNull(authorization.get());
    }

    // A client must keep credentials scoped to its configured backend.
    @Test
    void aDifferentBackendStartsWithoutCredentialsAndCannotBeReachedByAnAbsoluteRoute()
            throws Exception {
        authApi.login("candidate", "example-password");
        HttpServer nextBackend = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        nextBackend.createContext("/api/v1/test", exchange -> reply(exchange, 200, "{}"));
        nextBackend.start();
        try {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> apiClient.getJson(origin(nextBackend) + "/api/v1/test"));
            new ApiClient(origin(nextBackend), httpClient).getJson("/api/v1/test");
            assertNull(authorization.get());
        } finally {
            nextBackend.stop(0);
        }
    }

    // A delayed sign-in result must not restore a discarded credential.
    @Test
    void lateLoginCannotRestoreCredentialsAfterNavigation() throws Exception {
        CountDownLatch received = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        server.removeContext("/api/v1/auth/login");
        server.createContext(
                "/api/v1/auth/login",
                exchange -> {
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
            var pendingAccountSummary =
                    executor.submit(() -> authApi.login("candidate", "example-password"));
            try {
                assertTrue(received.await(5, TimeUnit.SECONDS));
                authApi.clearAuthentication();
            } finally {
                finish.countDown();
            }
            var error =
                    assertThrows(
                            ExecutionException.class,
                            () -> pendingAccountSummary.get(5, TimeUnit.SECONDS));
            assertInstanceOf(InterruptedException.class, error.getCause());
            apiClient.getJson("/api/v1/test");
            assertNull(authorization.get());
        }
    }

    private String loginJson() {
        return """
                {"accessToken":"%s","tokenType":"Bearer","expiresAt":"2099-01-01T00:00:00Z",
                 "account":{"id":1,"username":"Candidate"}}
                """
                .formatted(TOKEN);
    }

    private URI origin(HttpServer target) {
        return URI.create("http://127.0.0.1:" + target.getAddress().getPort());
    }

    private void reply(HttpExchange exchange, int code, String response) throws IOException {
        try (exchange) {
            requests.incrementAndGet();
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
