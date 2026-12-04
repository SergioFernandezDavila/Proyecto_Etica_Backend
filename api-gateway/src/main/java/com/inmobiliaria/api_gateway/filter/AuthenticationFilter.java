package com.inmobiliaria.api_gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.config.InternalProperties;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import com.inmobiliaria.api_gateway.service.PermissionService;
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
import org.springframework.http.server.reactive.ServerHttpRequest;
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

  @Autowired private PermissionService permissionService;

  @Autowired private InternalProperties internalProperties;

  // Endpoints that do not require JWT authentication
  private static final List<String> OPEN_ENDPOINTS =
      List.of(
          "/api/v1/auth/login",
          "/api/v1/auth/2fa/verify-login",
          "/api/v1/auth/logout",
          "/api/v1/auth/refresh",
          "/api/v1/auth/forgot-password",
          "/api/v1/auth/reset-password",
          "/eureka",
          "/v3/api-docs",
          "/swagger-ui",
          "/swagger-resources",
          "/webjars",
          "/identity-service/v3/api-docs",
          "/access-control-service/v3/api-docs",
          "/notification-service/v3/api-docs",
          "/property-service/v3/api-docs",
          "/user-service/v3/api-docs",
          "/visit-calendar-service/v3/api-docs",
          "/operation-service/v3/api-docs",
          "/contract-service/v3/api-docs");

  public AuthenticationFilter() {
    super(Config.class);
  }

  @Override
  public GatewayFilter apply(Config config) {
    return (exchange, chain) -> {
      HttpMethod method = exchange.getRequest().getMethod();
      if (method == HttpMethod.OPTIONS) {
        return chain.filter(exchange);
      }

      String path = exchange.getRequest().getURI().getPath();
      boolean isSecured =
          OPEN_ENDPOINTS.stream().noneMatch(uri -> path.equals(uri) || path.startsWith(uri + "/"));

      if (!isSecured) {
        ServerHttpRequest sanitizedRequest =
            sanitizeAndAddInternalToken(exchange.getRequest()).build();
        return chain.filter(exchange.mutate().request(sanitizedRequest).build());
      }

      if (!exchange.getRequest().getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
        return onError(
            exchange, "Missing Authorization header", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
      }

      String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
      if (authHeader == null || !authHeader.startsWith("Bearer ")) {
        return onError(
            exchange,
            "Invalid Authorization header format",
            "UNAUTHORIZED",
            HttpStatus.UNAUTHORIZED);
      }
      String token = authHeader.substring(7);

      Claims claims;
      try {
        jwtUtil.validateToken(token);
        claims = jwtUtil.getClaims(token);
      } catch (Exception e) {
        log.error("JWT Validation failed: {}", e.getMessage());
        return onError(
            exchange, "Invalid or expired token", "UNAUTHORIZED", HttpStatus.UNAUTHORIZED);
      }

      Object rolesObj = claims.get("roles");
      String rolesString = "";
      if (rolesObj instanceof List<?> rolesList) {
        rolesString = String.join(",", rolesList.stream().map(Object::toString).toList());
      }

      final String finalRolesString = rolesString;
      ServerHttpRequest mutatedRequest =
          sanitizeAndAddInternalToken(exchange.getRequest())
              .header("X-Auth-User-Id", claims.getSubject())
              .header("X-Auth-Roles", finalRolesString)
              .build();
      ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();

      return permissionService
          .checkPermission(finalRolesString, method, path)
          .flatMap(
              result -> {
                if (!result.allowed()) {
                  log.warn(
                      "Permission denied at gateway for user {} (roles [{}]) on {} {}: {}",
                      claims.getSubject(),
                      finalRolesString,
                      method,
                      path,
                      result.reason());
                  return onError(
                      mutatedExchange, result.reason(), "FORBIDDEN", HttpStatus.FORBIDDEN);
                }

                boolean isRoleMutation =
                    path.startsWith("/api/v1/roles")
                        && (method == HttpMethod.POST
                            || method == HttpMethod.PUT
                            || method == HttpMethod.PATCH
                            || method == HttpMethod.DELETE);

                if (isRoleMutation) {
                  return chain
                      .filter(mutatedExchange)
                      .doFinally(signalType -> permissionService.evictCache());
                }
                return chain.filter(mutatedExchange);
              });
    };
  }

  /**
   * Strips any client-supplied trust/identity headers to prevent header spoofing and injects the
   * shared internal token so downstream services can verify requests came from the Gateway.
   */
  private ServerHttpRequest.Builder sanitizeAndAddInternalToken(ServerHttpRequest request) {
    return request
        .mutate()
        .headers(
            headers -> {
              headers.remove(PermissionService.INTERNAL_TOKEN_HEADER);
              headers.remove("X-Auth-User-Id");
              headers.remove("X-Auth-Roles");
              headers.remove("X-Service-Name");
              headers.set(PermissionService.INTERNAL_TOKEN_HEADER, internalProperties.token());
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
