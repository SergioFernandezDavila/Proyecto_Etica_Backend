package com.inmobiliaria.user_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class UserContextFilter extends OncePerRequestFilter {

  private static final Logger logger = LoggerFactory.getLogger(UserContextFilter.class);

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String userId = request.getHeader("X-Auth-User-Id");
    String rolesHeader = request.getHeader("X-Auth-Roles");
    String serviceName = request.getHeader("X-Service-Name");
    boolean internalCall = "true".equalsIgnoreCase(request.getHeader("X-Internal-Call"));

    logger.debug("X-Auth-User-Id: {}", userId);
    logger.debug("X-Auth-Roles raw: {}", rolesHeader);
    logger.debug("X-Service-Name: {}", serviceName);

    if (userId != null && !userId.isBlank() && rolesHeader != null) {
      String cleanRoles = rolesHeader.replace("[", "").replace("]", "").replace(" ", "");
      logger.debug("X-Auth-Roles cleaned: {}", cleanRoles);

      if (!cleanRoles.isEmpty()) {
        List<SimpleGrantedAuthority> authorities =
            Arrays.stream(cleanRoles.split(","))
                .map(String::trim)
                .filter(role -> !role.isEmpty())
                .map(String::toUpperCase)
                .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role)
                .filter(role -> !role.isEmpty())
                .distinct()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .collect(Collectors.toList());

        logger.debug("Authorities created: {}", authorities);

        UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken(userId.trim(), null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
      }
    } else if (internalCall
        || "identity-service".equals(serviceName)
        || "visit-calendar-service".equals(serviceName)) {
      List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_SYSTEM"));
      String principal =
          (userId != null && !userId.isBlank())
              ? userId.trim()
              : (serviceName != null ? serviceName : "SYSTEM");
      UsernamePasswordAuthenticationToken authentication =
          new UsernamePasswordAuthenticationToken(principal, null, authorities);
      SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    filterChain.doFilter(request, response);
  }
}
