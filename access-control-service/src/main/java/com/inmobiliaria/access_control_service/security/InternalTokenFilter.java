package com.inmobiliaria.access_control_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.access_control_service.dto.response.ApiResponse;
import com.inmobiliaria.access_control_service.dto.response.ResponseFactory;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates the shared {@code X-Internal-Token} header so only the API Gateway and trusted
 * microservices can invoke endpoints on this service directly.
 */
@Slf4j
@Component
public class InternalTokenFilter extends OncePerRequestFilter {

  public static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

  private static final List<String> BYPASS_PREFIXES =
      List.of("/v3/api-docs", "/swagger-ui", "/actuator/health", "/actuator/info");

  private final byte[] expectedTokenBytes;
  private final ObjectMapper objectMapper;
  private final ResponseFactory responseFactory;

  public InternalTokenFilter(
      @Value("${app.internal.token:inmob-internal-secret-token-2026-change-in-prod}")
          String expectedToken,
      ObjectMapper objectMapper,
      ResponseFactory responseFactory) {
    this.expectedTokenBytes = expectedToken.getBytes(StandardCharsets.UTF_8);
    this.objectMapper = objectMapper;
    this.responseFactory = responseFactory;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI();
    return BYPASS_PREFIXES.stream().anyMatch(path::startsWith);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {

    String providedToken = request.getHeader(INTERNAL_TOKEN_HEADER);
    if (providedToken == null
        || !MessageDigest.isEqual(
            providedToken.getBytes(StandardCharsets.UTF_8), expectedTokenBytes)) {
      log.warn(
          "Rejected direct request without valid {}: {} {}",
          INTERNAL_TOKEN_HEADER,
          request.getMethod(),
          request.getRequestURI());
      SecurityContextHolder.clearContext();
      response.setStatus(HttpStatus.FORBIDDEN.value());
      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
      response.setCharacterEncoding(StandardCharsets.UTF_8.name());
      ApiResponse<Void> body =
          responseFactory.forbidden("Acceso denegado: token interno inválido o ausente.");
      response.getWriter().write(objectMapper.writeValueAsString(body));
      return;
    }

    filterChain.doFilter(request, response);
  }
}
