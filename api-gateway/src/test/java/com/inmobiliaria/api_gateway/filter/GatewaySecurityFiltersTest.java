package com.inmobiliaria.api_gateway.filter;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.config.JwtProperties;
import com.inmobiliaria.api_gateway.util.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class GatewaySecurityFiltersTest {

  private static final String SECRET =
      "bd2b1aaf7ef4f09be9f52ce2d8d599674d81aa9d6a4421696dc4d93dd0619d682ce56b4d64a9ef097761ced99e0f67265b5f76085e5b0ee7ca4696b2ad6fe2b2";

  @Test
  void sanitizationGlobalFilterStripsAllUntrustedHeadersOnPublicRoutes() {
    InternalHeaderSanitizationFilter filter = new InternalHeaderSanitizationFilter();
    assertEquals(Ordered.HIGHEST_PRECEDENCE, filter.getOrder());

    MockServerHttpRequest request =
        MockServerHttpRequest.get("/swagger-ui.html")
            .header(GatewayHeaders.X_INTERNAL_CALL, "true")
            .header(GatewayHeaders.X_AUTH_USER_ID, "spoofed-user")
            .header(GatewayHeaders.X_AUTH_ROLES, "ADMIN")
            .header(GatewayHeaders.X_SERVICE_NAME, "identity-service")
            .header(GatewayHeaders.X_ROLE_SYNC_SOURCE, "identity-service")
            .header("X-Confirm-Sensitive-Action", "CONFIRMED")
            .build();

    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

    filter
        .filter(
            exchange,
            ex -> {
              forwarded.set(ex);
              return Mono.empty();
            })
        .block();

    HttpHeaders outHeaders = forwarded.get().getRequest().getHeaders();
    for (String header : GatewayHeaders.UNTRUSTED_INBOUND_HEADERS) {
      assertFalse(outHeaders.containsKey(header), "Should strip header: " + header);
    }
    assertEquals("CONFIRMED", outHeaders.getFirst("X-Confirm-Sensitive-Action"));
  }

  @Test
  void authenticationFilterStripsSpoofedHeadersAndInjectsCleanNormalizedRoles() {
    JwtUtil jwtUtil = new JwtUtil();
    ReflectionTestUtils.setField(jwtUtil, "jwtProperties", new JwtProperties(SECRET));

    AuthenticationFilter authFilter = new AuthenticationFilter();
    ReflectionTestUtils.setField(authFilter, "jwtUtil", jwtUtil);
    ReflectionTestUtils.setField(
        authFilter, "objectMapper", new ObjectMapper().findAndRegisterModules());

    String jwt =
        Jwts.builder()
            .setSubject("ADM-1")
            .claim("email", "admin@inmobiliaria.com")
            .claim("roles", Arrays.asList("[ROLE_admin]", " agent ", "ADMIN", null, ""))
            .setIssuedAt(Date.from(Instant.now()))
            .setExpiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
            .compact();

    MockServerHttpRequest request =
        MockServerHttpRequest.get("/api/v1/properties")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
            .header(GatewayHeaders.X_INTERNAL_CALL, "true")
            .header(GatewayHeaders.X_AUTH_USER_ID, "FAKE")
            .header(GatewayHeaders.X_AUTH_ROLES, "FAKE")
            .build();

    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

    authFilter
        .apply(new AuthenticationFilter.Config())
        .filter(
            exchange,
            ex -> {
              forwarded.set(ex);
              return Mono.empty();
            })
        .block();

    HttpHeaders outHeaders = forwarded.get().getRequest().getHeaders();
    assertFalse(outHeaders.containsKey(GatewayHeaders.X_INTERNAL_CALL));
    assertEquals("ADM-1", outHeaders.getFirst(GatewayHeaders.X_AUTH_USER_ID));
    assertEquals("ADMIN,AGENT", outHeaders.getFirst(GatewayHeaders.X_AUTH_ROLES));
    assertEquals("admin@inmobiliaria.com", outHeaders.getFirst(GatewayHeaders.X_AUTH_USER_EMAIL));
  }

  @Test
  void authenticationFilterRejectsPreAuthScopeToken() {
    JwtUtil jwtUtil = new JwtUtil();
    ReflectionTestUtils.setField(jwtUtil, "jwtProperties", new JwtProperties(SECRET));

    AuthenticationFilter authFilter = new AuthenticationFilter();
    ReflectionTestUtils.setField(authFilter, "jwtUtil", jwtUtil);
    ReflectionTestUtils.setField(
        authFilter, "objectMapper", new ObjectMapper().findAndRegisterModules());

    String preAuthJwt =
        Jwts.builder()
            .setSubject("ADM-1")
            .claim("scope", "2FA_PRE_AUTH")
            .setIssuedAt(Date.from(Instant.now()))
            .setExpiration(Date.from(Instant.now().plusSeconds(300)))
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
            .compact();

    MockServerHttpRequest request =
        MockServerHttpRequest.get("/api/v1/properties")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + preAuthJwt)
            .build();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);

    authFilter
        .apply(new AuthenticationFilter.Config())
        .filter(exchange, ex -> Mono.empty())
        .block();

    assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
  }

  @Test
  void extractNormalizedRolesCsvHandlesListsAndStringsCleanly() {
    assertEquals(
        "ADMIN,AGENT",
        AuthenticationFilter.extractNormalizedRolesCsv(
            List.of("[ADMIN]", " ROLE_agent ", "admin")));
    assertEquals(
        "OSI,OWNER", AuthenticationFilter.extractNormalizedRolesCsv("[ROLE_osi, owner, ]"));
    assertEquals("", AuthenticationFilter.extractNormalizedRolesCsv(null));
  }
}
