package com.inmobiliaria.identity_service.service;

import static org.junit.jupiter.api.Assertions.*;

import com.inmobiliaria.identity_service.client.RoleFeignClient;
import com.inmobiliaria.identity_service.config.JwtProperties;
import com.inmobiliaria.identity_service.dto.response.ExternalRoleResponse;
import com.inmobiliaria.identity_service.exception.ValidationException;
import com.inmobiliaria.identity_service.security.JwtService;
import com.inmobiliaria.identity_service.security.UserPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class RoleClientServiceTest {

  private RoleClientService createService(List<ExternalRoleResponse> foundRoles) {
    RoleFeignClient client =
        (RoleFeignClient)
            Proxy.newProxyInstance(
                RoleFeignClient.class.getClassLoader(),
                new Class<?>[] {RoleFeignClient.class},
                (proxy, method, args) ->
                    switch (method.getName()) {
                      case "findByIds" -> foundRoles;
                      default -> throw new UnsupportedOperationException(method.getName());
                    });
    return new RoleClientService(client);
  }

  @Test
  void resolveAndValidateRolesRejectsNullBlankAndMissingRoles() {
    RoleClientService service =
        createService(List.of(new ExternalRoleResponse("rol_admin", "ADMIN", true)));

    assertThrows(ValidationException.class, () -> service.resolveAndValidateRoles(null));
    assertThrows(ValidationException.class, () -> service.resolveAndValidateRoles(List.of()));
    assertThrows(
        ValidationException.class,
        () -> service.resolveAndValidateRoles(Arrays.asList("rol_admin", " ")));
    assertThrows(
        ValidationException.class,
        () -> service.resolveAndValidateRoles(List.of("rol_admin", "UNKNOWN")));
  }

  @Test
  void resolveRoleCodesNormalizesAndDeduplicatesCodesForJwt() {
    RoleClientService service =
        createService(
            List.of(
                new ExternalRoleResponse("rol_admin", "ROLE_admin", true),
                new ExternalRoleResponse("rol_agent", "agent", true),
                new ExternalRoleResponse("rol_inactive", "INACTIVE", false)));

    List<String> codes = service.resolveRoleCodes(List.of("rol_admin", "ADMIN", "rol_agent"));

    assertEquals(List.of("ADMIN", "AGENT"), codes);

    String secret =
        "bd2b1aaf7ef4f09be9f52ce2d8d599674d81aa9d6a4421696dc4d93dd0619d682ce56b4d64a9ef097761ced99e0f67265b5f76085e5b0ee7ca4696b2ad6fe2b2";
    JwtService jwtService = new JwtService(new JwtProperties(secret, 3600));
    UserPrincipal principal =
        new UserPrincipal("USR-1", "test@inmobiliaria.com", codes, "EMPLOYEE", "ACTIVE");

    String token = jwtService.generateAccessToken(principal);
    Claims claims =
        Jwts.parserBuilder()
            .setSigningKey(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
            .build()
            .parseClaimsJws(token)
            .getBody();

    assertEquals(List.of("ADMIN", "AGENT"), claims.get("roles", List.class));
  }
}
