package com.inmobiliaria.user_service.config;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

public class NotificationFeignConfig {

  @Value("${app.internal.token:inmob-internal-secret-token-2026-change-in-prod}")
  private String internalToken;

  @Bean
  public RequestInterceptor notificationRequestInterceptor() {
    return template -> {
      template.header("X-Service-Name", "user-service");
      template.header("X-Internal-Token", internalToken);
    };
  }
}
