package com.inmobiliaria.identity_service.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.identity_service.dto.response.ResponseFactory;
import com.inmobiliaria.identity_service.security.InternalTokenFilter;
import com.inmobiliaria.identity_service.security.UserContextFilter;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

  private final InternalTokenFilter internalTokenFilter;
  private final UserContextFilter userContextFilter;
  private final ObjectMapper objectMapper;
  private final ResponseFactory responseFactory;

  public SecurityConfig(
      InternalTokenFilter internalTokenFilter,
      UserContextFilter userContextFilter,
      ObjectMapper objectMapper,
      ResponseFactory responseFactory) {
    this.internalTokenFilter = internalTokenFilter;
    this.userContextFilter = userContextFilter;
    this.objectMapper = objectMapper;
    this.responseFactory = responseFactory;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .exceptionHandling(
            ex ->
                ex.accessDeniedHandler(
                        (request, response, accessDeniedException) -> {
                          response.setStatus(HttpStatus.FORBIDDEN.value());
                          response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                          response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                          response
                              .getWriter()
                              .write(
                                  objectMapper.writeValueAsString(
                                      responseFactory.forbidden(
                                          "Acceso denegado: no cuenta con los permisos necesarios.")));
                        })
                    .authenticationEntryPoint(
                        (request, response, authException) -> {
                          response.setStatus(HttpStatus.UNAUTHORIZED.value());
                          response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                          response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                          response
                              .getWriter()
                              .write(
                                  objectMapper.writeValueAsString(
                                      responseFactory.unauthorized(
                                          "Autenticación requerida para acceder a este recurso.")));
                        }))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/auth/**")
                    .permitAll()
                    .requestMatchers("/users/admins")
                    .permitAll()
                    .requestMatchers("/actuator/**")
                    .permitAll()
                    .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                    .permitAll()
                    .requestMatchers("/users/**")
                    .authenticated()
                    .anyRequest()
                    .authenticated())
        .addFilterBefore(userContextFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(internalTokenFilter, UserContextFilter.class);

    return http.build();
  }
}
