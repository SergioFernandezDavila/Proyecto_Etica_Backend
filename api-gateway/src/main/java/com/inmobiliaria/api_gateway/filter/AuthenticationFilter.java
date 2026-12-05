package com.inmobiliaria.api_gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import com.inmobiliaria.api_gateway.util.JwtUtil;
import io.jsonwebtoken.Claims;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
          "/api/v1/auth/change-password",
          "/api/v1/auth/forgot-password",
          "/api/v1/auth/reset-password");

  public AuthenticationFilter() {
    super(Config.class);
  }

  @Override
  public GatewayFilter apply(Config config) {
    return (exchange, chain) -> {
      // Defensa en profundidad: limpiar headers internos/de identidad incluso antes de OPTIONS o
      // rutas abiertas
      var sanitizedRequest =
          exchange.getRequest().mutate().headers(GatewayHeaders::stripUntrustedHeaders).build();
      exchange = exchange.mutate().request(sanitizedRequest).build();

      if (exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
        return chain.filter(exchange);
      }

      String path = exchange.getRequest().getURI().getPath();
      boolean isSecured =
          OPEN_ENDPOINTS.stream().noneMatch(uri -> path.equals(uri) || path.startsWith(uri + "/"));

      if (!isSecured) {
        return chain.filter(exchange);
      }

      String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
      if (authHeader == null) {
        return onError(
            exchange, "Missing Authorization header", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
      }
      if (!authHeader.startsWith("Bearer ")) {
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

        String userId = claims.getSubject();
        if (userId == null || userId.isBlank()) {
          return onError(
              exchange, "Invalid token subject", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
        }

        String rolesCsv = extractNormalizedRolesCsv(claims.get("roles"));
        String email = claims.get("email", String.class);

        var requestBuilder =
            exchange
                .getRequest()
                .mutate()
                .header(GatewayHeaders.X_AUTH_USER_ID, userId.trim())
                .header(GatewayHeaders.X_AUTH_ROLES, rolesCsv);

        if (email != null && !email.isBlank()) {
          requestBuilder.header(GatewayHeaders.X_AUTH_USER_EMAIL, email.trim());
        }

        exchange = exchange.mutate().request(requestBuilder.build()).build();
      } catch (Exception e) {
        log.warn("JWT Validation failed: {}", e.getMessage());
        return onError(
            exchange, "Invalid or expired token", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
      }
      return chain.filter(exchange);
    };
  }

  static String extractNormalizedRolesCsv(Object rolesClaim) {
    Stream<String> rawStream;
    if (rolesClaim instanceof Collection<?> collection) {
      rawStream = collection.stream().filter(java.util.Objects::nonNull).map(Object::toString);
    } else if (rolesClaim instanceof String str) {
      rawStream = Stream.of(str);
    } else {
      return "";
    }

    return rawStream
        .map(s -> s.replace("[", "").replace("]", ""))
        .flatMap(s -> Arrays.stream(s.split(",")))
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .map(String::toUpperCase)
        .map(s -> s.startsWith("ROLE_") ? s.substring(5) : s)
        .filter(s -> !s.isEmpty())
        .distinct()
        .collect(Collectors.joining(","));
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
