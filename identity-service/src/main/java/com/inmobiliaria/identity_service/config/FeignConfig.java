package com.inmobiliaria.identity_service.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.codec.Decoder;
import jakarta.servlet.http.HttpServletRequest;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
public class FeignConfig {

  @Value("${app.internal.token:inmob-internal-secret-token-2026-change-in-prod}")
  private String internalToken;

  @Bean
  public RequestInterceptor requestInterceptor() {
    return requestTemplate -> {
      requestTemplate.header("X-Service-Name", "identity-service");
      requestTemplate.header("X-Internal-Token", internalToken);

      ServletRequestAttributes attributes =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attributes != null) {
        HttpServletRequest request = attributes.getRequest();
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null) {
          requestTemplate.header("Authorization", authHeader);
        }

        String userId = request.getHeader("X-Auth-User-Id");
        String roles = request.getHeader("X-Auth-Roles");
        if (userId != null) {
          requestTemplate.header("X-Auth-User-Id", userId);
        }
        if (roles != null) {
          requestTemplate.header("X-Auth-Roles", roles);
        }
      }

      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      if (auth != null && auth.isAuthenticated()) {
        if (!requestTemplate.headers().containsKey("X-Auth-User-Id") && auth.getName() != null) {
          requestTemplate.header("X-Auth-User-Id", auth.getName());
        }
        if (!requestTemplate.headers().containsKey("X-Auth-Roles")
            && auth.getAuthorities() != null) {
          String roles =
              auth.getAuthorities().stream()
                  .map(GrantedAuthority::getAuthority)
                  .map(role -> role.replace("ROLE_", ""))
                  .collect(Collectors.joining(","));
          if (!roles.isBlank()) {
            requestTemplate.header("X-Auth-Roles", roles);
          }
        }
      }
    };
  }

  @Bean
  public Decoder feignDecoder(ObjectMapper objectMapper) {
    return new StandardApiResponseDecoder(objectMapper);
  }
}
