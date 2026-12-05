package com.inmobiliaria.access_control_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class UserContextFilter extends OncePerRequestFilter {

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {

    String userId = request.getHeader("X-Auth-User-Id");
    String rolesHeader = request.getHeader("X-Auth-Roles");

    if (userId != null && rolesHeader != null && !rolesHeader.isBlank()) {
      String cleanRoles = rolesHeader.replace("[", "").replace("]", "").replace(" ", "");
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

      UsernamePasswordAuthenticationToken authentication =
          new UsernamePasswordAuthenticationToken(userId, null, authorities);

      SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    filterChain.doFilter(request, response);
  }
}
