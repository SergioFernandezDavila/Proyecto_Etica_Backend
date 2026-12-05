package com.inmobiliaria.api_gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * High-priority global filter that strips any externally supplied internal/identity headers before
 * routing or authentication, covering both public and secured routes.
 */
@Component
public class InternalHeaderSanitizationFilter implements GlobalFilter, Ordered {

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    ServerHttpRequest sanitizedRequest =
        exchange.getRequest().mutate().headers(GatewayHeaders::stripUntrustedHeaders).build();
    return chain.filter(exchange.mutate().request(sanitizedRequest).build());
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }
}
