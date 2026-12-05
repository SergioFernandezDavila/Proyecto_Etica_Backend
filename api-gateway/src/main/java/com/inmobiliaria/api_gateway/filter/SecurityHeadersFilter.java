package com.inmobiliaria.api_gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class SecurityHeadersFilter implements GlobalFilter, Ordered {

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    exchange
        .getResponse()
        .beforeCommit(
            () -> {
              HttpHeaders headers = exchange.getResponse().getHeaders();
              headers.set("X-Content-Type-Options", "nosniff");
              headers.set("X-Frame-Options", "DENY");
              headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
              headers.set(
                  "Permissions-Policy", "geolocation=(), microphone=(), camera=(), payment=()");
              headers.set(
                  "Content-Security-Policy",
                  "default-src 'self'; frame-ancestors 'none'; object-src 'none'; base-uri 'self'");
              headers.set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
              headers.set("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
              headers.set("Pragma", "no-cache");
              headers.remove("Server");
              headers.remove("X-Powered-By");
              return Mono.empty();
            });
    return chain.filter(exchange);
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE + 1;
  }
}
