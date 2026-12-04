package com.inmobiliaria.identity_service.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.identity_service.client.NotificationClient;
import com.inmobiliaria.identity_service.client.UserServiceClient;
import com.inmobiliaria.identity_service.domain.UserType;
import com.inmobiliaria.identity_service.dto.request.AssignRoleRequest;
import com.inmobiliaria.identity_service.dto.request.CreateUserRequest;
import com.inmobiliaria.identity_service.dto.response.ApiResponse;
import com.inmobiliaria.identity_service.dto.response.ResponseFactory;
import com.inmobiliaria.identity_service.exception.AccessDeniedException;
import com.inmobiliaria.identity_service.exception.GlobalExceptionHandler;
import com.inmobiliaria.identity_service.repository.UserRepository;
import com.inmobiliaria.identity_service.service.AuditService;
import com.inmobiliaria.identity_service.service.RoleClientService;
import com.inmobiliaria.identity_service.service.UserService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class SecurityControlsTest {

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  private UserService createUserService(RoleClientService roleClientService) {
    return new UserService(
        mock(UserRepository.class),
        new BCryptPasswordEncoder(),
        roleClientService,
        mock(NotificationClient.class),
        mock(UserServiceClient.class),
        new PasswordPolicyValidator(new BCryptPasswordEncoder()),
        mock(AuditService.class));
  }

  @Test
  void userType_includesSeguridadRole() {
    assertThat(UserType.valueOf("SEGURIDAD")).isEqualTo(UserType.SEGURIDAD);
  }

  @Test
  void assignRole_selfAssignmentThrowsAccessDenied() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "admin-1", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

    UserService userService = createUserService(mock(RoleClientService.class));
    assertThatThrownBy(
            () -> userService.assignRole("admin-1", new AssignRoleRequest(List.of("rol_admin"))))
        .isInstanceOf(AccessDeniedException.class)
        .hasMessageContaining("auto-asignarse");
  }

  @Test
  void createAsAgent_rejectsPrivilegedUserTypeAndPrivilegedRoleIdsWithAccessDenied() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "agent-1", null, List.of(new SimpleGrantedAuthority("ROLE_AGENT"))));

    RoleClientService roleClientService = mock(RoleClientService.class);
    when(roleClientService.resolveRoleCodes(List.of("rol_admin"))).thenReturn(List.of("ADMIN"));
    UserService userService = createUserService(roleClientService);

    CreateUserRequest createAdminReq =
        new CreateUserRequest(
            "Ana",
            "Sec",
            "ana@inmob.com",
            UserType.SEGURIDAD,
            List.of("rol_seguridad"),
            LocalDate.of(1990, 1, 1),
            "70000001",
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            "agent-1",
            null,
            null,
            null);

    assertThatThrownBy(() -> userService.create(createAdminReq))
        .isInstanceOf(AccessDeniedException.class);

    CreateUserRequest escalateRoleReq =
        new CreateUserRequest(
            "Luis",
            "Client",
            "luis@inmob.com",
            UserType.INTERESTED_CLIENT,
            List.of("rol_admin"),
            LocalDate.of(1992, 5, 10),
            "70000002",
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            "agent-1",
            null,
            null,
            null);

    assertThatThrownBy(() -> userService.create(escalateRoleReq))
        .isInstanceOf(AccessDeniedException.class);
  }

  @Test
  void internalTokenFilter_blocksDirectCallsWithoutSecret() throws Exception {
    InternalTokenFilter filter =
        new InternalTokenFilter(
            "expected-secret", new ObjectMapper().findAndRegisterModules(), new ResponseFactory());

    MockHttpServletRequest invalidReq = new MockHttpServletRequest("GET", "/users/admins");
    MockHttpServletResponse invalidResp = new MockHttpServletResponse();
    filter.doFilter(invalidReq, invalidResp, new MockFilterChain());
    assertThat(invalidResp.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @Test
  void globalExceptionHandler_returns403ForAuthorizationAndAccessDenied() {
    GlobalExceptionHandler handler = new GlobalExceptionHandler(new ResponseFactory());

    ResponseEntity<ApiResponse<Void>> springDenied =
        handler.handleAccessDenied(new AuthorizationDeniedException("Access Denied"));
    assertThat(springDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

    ResponseEntity<ApiResponse<Void>> customDenied =
        handler.handleAccessDenied(new AccessDeniedException("No autorizado para crear admin"));
    assertThat(customDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(customDenied.getBody()).isNotNull();
    assertThat(customDenied.getBody().getMessage()).contains("No autorizado para crear admin");
  }
}
