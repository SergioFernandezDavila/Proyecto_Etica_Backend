package com.inmobiliaria.api_gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * SEGURIDAD (A07 - fuerza bruta): limita la cantidad de solicitudes por IP a los endpoints de
 * autenticación sensibles dentro de una ventana deslizante. Se complementa con el bloqueo de cuenta
 * al tercer intento fallido.
 */
@Slf4j
@Component
public class LoginRateLimitFilter implements GlobalFilter, Ordered {

  private static final long WINDOW_MS = 60_000L;
  private static final int MAX_LOGIN_PER_WINDOW = 10;
  private static final int MAX_SENSITIVE_PER_WINDOW = 5;
  private static final int MAX_TRACKED_KEYS = 20_000;

  private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

  @Autowired private ObjectMapper objectMapper;

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    if (exchange.getRequest().getMethod() != HttpMethod.POST) {
      return chain.filter(exchange);
    }
    String path = exchange.getRequest().getURI().getPath();
    int limit = limitFor(path);
    if (limit == 0) {
      return chain.filter(exchange);
    }

    var remote = exchange.getRequest().getRemoteAddress();
    String ip =
        (remote != null && remote.getAddress() != null)
            ? remote.getAddress().getHostAddress()
            : "UNKNOWN";
    String key = ip + "|" + path;
    long now = System.currentTimeMillis();

    if (hits.size() > MAX_TRACKED_KEYS) {
      hits.entrySet().removeIf(e -> isExpired(e.getValue(), now));
    }

    Deque<Long> window = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
    boolean allowed;
    long retryAfterSeconds = 1;
    synchronized (window) {
      while (!window.isEmpty() && now - window.peekFirst() > WINDOW_MS) {
        window.pollFirst();
      }
      allowed = window.size() < limit;
      if (allowed) {
        window.addLast(now);
      } else {
        retryAfterSeconds = Math.max(1, (WINDOW_MS - (now - window.peekFirst())) / 1000);
      }
    }

    if (allowed) {
      return chain.filter(exchange);
    }

    log.warn("Rate limit excedido para {} en {}", ip, path);
    ServerHttpResponse response = exchange.getResponse();
    response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    response.getHeaders().set("Retry-After", String.valueOf(retryAfterSeconds));
    try {
      byte[] bytes =
          objectMapper.writeValueAsBytes(
              ApiResponse.error(
                  "Too many requests", "TOO_MANY_REQUESTS", "Demasiados intentos. Intente luego."));
      DataBuffer buffer = response.bufferFactory().wrap(bytes);
      return response.writeWith(Mono.just(buffer));
    } catch (JsonProcessingException e) {
      return response.setComplete();
    }
  }

  private int limitFor(String path) {
    if (path.equals("/api/v1/auth/login")
        || path.equals("/api/v1/auth/2fa/verify-login")
        || path.equals("/api/v1/auth/change-password")) {
      return MAX_LOGIN_PER_WINDOW;
    }
    if (path.equals("/api/v1/auth/resend-temp-password")) {
      return MAX_SENSITIVE_PER_WINDOW;
    }
    return 0;
  }

  private boolean isExpired(Deque<Long> window, long now) {
    synchronized (window) {
      return window.isEmpty() || now - window.peekLast() > WINDOW_MS;
    }
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE + 1;
  }
}
