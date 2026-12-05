package com.inmobiliaria.api_gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import com.inmobiliaria.api_gateway.util.JwtUtil;
import io.jsonwebtoken.Claims;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Slf4j
@Component
public class AuthenticationFilter
    extends AbstractGatewayFilterFactory<AuthenticationFilter.Config> {

  @Autowired private JwtUtil jwtUtil;

  @Autowired private ObjectMapper objectMapper;

  // Endpoints that do not require authentication
  private static final List<String> OPEN_ENDPOINTS =
      List.of(
          "/api/v1/auth/login",
          "/api/v1/auth/2fa/verify-login",
          "/api/v1/auth/logout",
          "/api/v1/auth/refresh",
          "/api/v1/auth/change-password");

  public AuthenticationFilter() {
    super(Config.class);
  }

  @Override
  public GatewayFilter apply(Config config) {
    return ((exchange, chain) -> {
      if (exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
        return chain.filter(exchange);
      }
      String path = exchange.getRequest().getURI().getPath();

      // SEGURIDAD (A09): la IP del cliente la fija el gateway; nunca se confía en la del cliente
      var remote = exchange.getRequest().getRemoteAddress();
      final String clientIp =
          (remote != null && remote.getAddress() != null)
              ? remote.getAddress().getHostAddress()
              : "UNKNOWN";

      // SEGURIDAD (Mediación completa): eliminar SIEMPRE headers internos que un cliente intente
      // inyectar
      var sanitizedRequest =
          exchange
              .getRequest()
              .mutate()
              .headers(
                  httpHeaders -> {
                    httpHeaders.remove("X-Auth-User-Id");
                    httpHeaders.remove("X-Auth-Roles");
                    httpHeaders.remove("X-Auth-User-Email");
                    httpHeaders.remove("X-Auth-User-Name");
                    httpHeaders.remove("X-Service-Name");
                    httpHeaders.remove("X-Internal-Call");
                    httpHeaders.remove("X-User-Id");
                    httpHeaders.remove("X-User-Role");
                    httpHeaders.remove("X-User-Name");
                    httpHeaders.remove("X-Agent-Id");
                    httpHeaders.remove("X-Client-IP");
                    httpHeaders.set("X-Client-IP", clientIp);
                  })
              .build();
      exchange = exchange.mutate().request(sanitizedRequest).build();

      boolean isSecured =
          OPEN_ENDPOINTS.stream().noneMatch(uri -> path.equals(uri) || path.startsWith(uri + "/"));

      if (isSecured) {
        if (!exchange.getRequest().getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
          return onError(
              exchange, "Missing Authorization header", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
          return onError(
              exchange, "Invalid Authorization header", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
        String token = authHeader.substring(7);

        try {
          jwtUtil.validateToken(token);
          Claims claims = jwtUtil.getClaims(token);

          // Bloquear tokens de alcance restringido (ej. 2FA_PRE_AUTH o PASSWORD_CHANGE_ONLY)
          String scope = claims.get("scope", String.class);
          if (scope != null && !scope.isBlank()) {
            return onError(
                exchange,
                "Token scope is not authorized for this resource",
                "FORBIDDEN",
                HttpStatus.FORBIDDEN);
          }

          Object rolesObj = claims.get("roles");
          String rolesString = "";
          if (rolesObj instanceof List<?> rolesList) {
            rolesString = String.join(",", rolesList.stream().map(Object::toString).toList());
          }

          String email = claims.get("email", String.class);

          var requestBuilder =
              exchange
                  .getRequest()
                  .mutate()
                  .header("X-Auth-User-Id", claims.getSubject())
                  .header("X-Auth-Roles", rolesString);

          if (email != null && !email.isBlank()) {
            requestBuilder.header("X-Auth-User-Email", email);
          }

          exchange = exchange.mutate().request(requestBuilder.build()).build();
        } catch (Exception e) {
          log.warn("JWT Validation failed: {}", e.getMessage());
          return onError(
              exchange, "Invalid or expired token", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
      }
      return chain.filter(exchange);
    });
  }

  private Mono<Void> onError(
      ServerWebExchange exchange, String message, String code, HttpStatus status) {
    ServerHttpResponse response = exchange.getResponse();
    response.setStatusCode(status);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

    ApiResponse<Void> apiResponse = ApiResponse.error(message, code, message);

    try {
      byte[] bytes = objectMapper.writeValueAsBytes(apiResponse);
      DataBuffer buffer = response.bufferFactory().wrap(bytes);
      return response.writeWith(Mono.just(buffer));
    } catch (JsonProcessingException e) {
      log.error("Failed to serialize error response", e);
      return response.setComplete();
    }
  }

  public static class Config {}
}
