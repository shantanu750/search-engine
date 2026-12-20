package com.shantanu.search.security;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminSecurityTest {

    @LocalServerPort int port;
    @Autowired JwtService jwtService;
    @Autowired ObjectMapper mapper;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void adminEndpointRejectsUnauthenticatedWith401() throws Exception {
        HttpRequest req = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/admin/index/stats"))
                .GET()
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, res.statusCode());
    }

    @Test
    void adminEndpointRejectsUserRoleWith403() throws Exception {
        String userToken = jwtService.issue(100L, "user@example.com", "USER");
        HttpRequest req = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/admin/index/stats"))
                .header("Authorization", "Bearer " + userToken)
                .GET()
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, res.statusCode());
    }

    @Test
    void adminEndpointAllowsAdminRoleWith200() throws Exception {
        String adminToken = jwtService.issue(1L, "admin@example.com", "ADMIN");
        HttpRequest req = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/v1/admin/index/stats"))
                .header("Authorization", "Bearer " + adminToken)
                .GET()
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, res.statusCode());
    }

    @Test
    void jwtServiceFailsFastOnMissingOrShortSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtService("", 3600, mapper));
        assertThrows(IllegalStateException.class, () -> new JwtService("too-short-secret", 3600, mapper));
    }
}
