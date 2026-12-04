package com.inmobiliaria.contract_service.security;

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

    if (userId != null && !userId.isBlank() && rolesHeader != null && !rolesHeader.isBlank()) {
      String cleanRoles = rolesHeader.replace("[", "").replace("]", "").replace(" ", "");
      List<SimpleGrantedAuthority> authorities =
          Arrays.stream(cleanRoles.split(","))
              .filter(role -> !role.isEmpty())
              .map(
                  role -> {
                    String r = role.trim().toUpperCase();
                    return new SimpleGrantedAuthority(r.startsWith("ROLE_") ? r : "ROLE_" + r);
                  })
              .collect(Collectors.toList());

      UsernamePasswordAuthenticationToken auth =
          new UsernamePasswordAuthenticationToken(userId, null, authorities);
      SecurityContextHolder.getContext().setAuthentication(auth);
    }

    filterChain.doFilter(request, response);
  }
}
