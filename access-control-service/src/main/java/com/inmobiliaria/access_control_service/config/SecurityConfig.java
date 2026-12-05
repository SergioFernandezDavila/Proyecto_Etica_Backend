package com.inmobiliaria.access_control_service.config;

import com.inmobiliaria.access_control_service.security.UserContextFilter;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

  private static final Set<String> TRUSTED_INTERNAL_SERVICES =
      Set.of("identity-service", "user-service", "property-service");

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
                auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                    .permitAll()
                    .requestMatchers("/actuator/health")
                    .permitAll()
                    .requestMatchers("/roles/list", "/roles/validate")
                    .access(
                        (authenticationSupplier, context) -> {
                          String serviceName = context.getRequest().getHeader("X-Service-Name");
                          boolean isTrustedService =
                              serviceName != null
                                  && TRUSTED_INTERNAL_SERVICES.contains(serviceName.trim());
                          Authentication authentication = authenticationSupplier.get();
                          boolean isAuthenticated =
                              authentication != null
                                  && authentication.isAuthenticated()
                                  && !"anonymousUser".equals(authentication.getPrincipal());
                          return new AuthorizationDecision(isTrustedService || isAuthenticated);
                        })
                    .anyRequest()
                    .authenticated())
        .addFilterBefore(userContextFilter, UsernamePasswordAuthenticationFilter.class);

    return http.build();
  }
}
