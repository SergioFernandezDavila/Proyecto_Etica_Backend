package com.inmobiliaria.api_gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.config.InternalProperties;
import com.inmobiliaria.api_gateway.config.JwtProperties;
import com.inmobiliaria.api_gateway.service.PermissionService;
import com.inmobiliaria.api_gateway.service.PermissionService.PermissionCheckResult;
import com.inmobiliaria.api_gateway.util.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

class AuthenticationFilterTest {

  private static final String SECRET =
      "bd2b1aaf7ef4f09be9f52ce2d8d599674d81aa9d6a4421696dc4d93dd0619d682ce56b4d64a9ef097761ced99e0f67265b5f76085e5b0ee7ca4696b2ad6fe2b2";

  private AuthenticationFilter filter;
  private PermissionService permissionService;
  private GatewayFilter gatewayFilter;

  @BeforeEach
  void setUp() {
    JwtUtil jwtUtil = new JwtUtil();
    ReflectionTestUtils.setField(jwtUtil, "jwtProperties", new JwtProperties(SECRET));

    permissionService = mock(PermissionService.class);
    filter = new AuthenticationFilter();
    ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
    ReflectionTestUtils.setField(
        filter, "objectMapper", new ObjectMapper().findAndRegisterModules());
    ReflectionTestUtils.setField(filter, "permissionService", permissionService);
    ReflectionTestUtils.setField(
        filter, "internalProperties", new InternalProperties("secret-internal-token"));

    gatewayFilter = filter.apply(new AuthenticationFilter.Config());
  }

  private String generateToken(String userId, List<String> roles) {
    return Jwts.builder()
        .setSubject(userId)
        .claim("roles", roles)
        .setIssuedAt(new Date())
        .setExpiration(new Date(System.currentTimeMillis() + 60_000))
        .signWith(
            Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS512)
        .compact();
  }

  @Test
  void rejectsSpoofedServiceNameHeaderWithoutJwt() {
    MockServerHttpRequest request =
        MockServerHttpRequest.get("/api/v1/users/admins")
            .header("X-Service-Name", "visit-calendar-service")
            .build();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);

    GatewayFilterChain chain = ex -> Mono.empty();
    gatewayFilter.filter(exchange, chain).block();

    assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void openEndpointStripsSpoofedHeadersAndInjectsInternalToken() {
    MockServerHttpRequest request =
        MockServerHttpRequest.post("/api/v1/auth/login")
            .header("X-Auth-User-Id", "spoofed-admin")
            .header("X-Service-Name", "visit-calendar-service")
            .header("X-Internal-Token", "wrong-token")
            .build();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

    gatewayFilter
        .filter(
            exchange,
            ex -> {
              forwarded.set(ex);
              return Mono.empty();
            })
        .block();

    assertThat(forwarded.get()).isNotNull();
    HttpHeaders headers = forwarded.get().getRequest().getHeaders();
    assertThat(headers.getFirst("X-Internal-Token")).isEqualTo("secret-internal-token");
    assertThat(headers.getFirst("X-Auth-User-Id")).isNull();
    assertThat(headers.getFirst("X-Service-Name")).isNull();
  }

  @Test
  void returns403WhenPermissionServiceDenies() {
    String token = generateToken("user-1", List.of("OWNER"));
    when(permissionService.checkPermission(
            eq("OWNER"), eq(HttpMethod.DELETE), eq("/api/v1/users/99")))
        .thenReturn(Mono.just(PermissionCheckResult.denied("Acceso denegado", "users", "delete")));

    MockServerHttpRequest request =
        MockServerHttpRequest.delete("/api/v1/users/99")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .build();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);

    gatewayFilter.filter(exchange, ex -> Mono.empty()).block();

    assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void forwardsValidJwtWithInternalTokenAndAuthHeaders() {
    String token = generateToken("admin-1", List.of("ADMIN"));
    when(permissionService.checkPermission(
            eq("ADMIN"), eq(HttpMethod.GET), eq("/api/v1/roles/matrix")))
        .thenReturn(Mono.just(PermissionCheckResult.allowed("users", "read")));

    MockServerHttpRequest request =
        MockServerHttpRequest.get("/api/v1/roles/matrix")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .build();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

    gatewayFilter
        .filter(
            exchange,
            ex -> {
              forwarded.set(ex);
              return Mono.empty();
            })
        .block();

    assertThat(forwarded.get()).isNotNull();
    HttpHeaders headers = forwarded.get().getRequest().getHeaders();
    assertThat(headers.getFirst("X-Internal-Token")).isEqualTo("secret-internal-token");
    assertThat(headers.getFirst("X-Auth-User-Id")).isEqualTo("admin-1");
    assertThat(headers.getFirst("X-Auth-Roles")).isEqualTo("ADMIN");
  }
}
