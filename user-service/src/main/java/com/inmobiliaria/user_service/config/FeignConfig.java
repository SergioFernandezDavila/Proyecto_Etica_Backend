package com.inmobiliaria.user_service.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.codec.Decoder;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
public class FeignConfig {

  @Bean
  public RequestInterceptor requestInterceptor() {
    return requestTemplate -> {
      requestTemplate.header("X-Service-Name", "user-service");

      ServletRequestAttributes attributes =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attributes != null) {
        HttpServletRequest request = attributes.getRequest();

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && !authHeader.isEmpty()) {
          requestTemplate.header("Authorization", authHeader);
        }

        String userId = request.getHeader("X-Auth-User-Id");
        String roles = request.getHeader("X-Auth-Roles");

        if (userId != null && !requestTemplate.headers().containsKey("X-Auth-User-Id")) {
          requestTemplate.header("X-Auth-User-Id", userId);
        }
        if (roles != null && !requestTemplate.headers().containsKey("X-Auth-Roles")) {
          requestTemplate.header("X-Auth-Roles", roles);
        }
      }
    };
  }

  @Bean
  public Decoder feignDecoder(ObjectMapper objectMapper) {
    return new StandardApiResponseDecoder(objectMapper);
  }
}
