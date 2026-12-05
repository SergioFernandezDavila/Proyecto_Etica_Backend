package com.inmobiliaria.identity_service.config;

import com.inmobiliaria.identity_service.security.UserContextFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

  private final UserContextFilter userContextFilter;

  public SecurityConfig(UserContextFilter userContextFilter) {
    this.userContextFilter = userContextFilter;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session ->
                session.sessionCreationPolicy(
                    org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/auth/login",
                        "/auth/refresh",
                        "/auth/change-password",
                        "/auth/2fa/verify-login")
                    .permitAll()
                    .requestMatchers("/actuator/health")
                    .permitAll()
                    .requestMatchers("/users/admins")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .addFilterBefore(userContextFilter, UsernamePasswordAuthenticationFilter.class);

    return http.build();
  }
}
