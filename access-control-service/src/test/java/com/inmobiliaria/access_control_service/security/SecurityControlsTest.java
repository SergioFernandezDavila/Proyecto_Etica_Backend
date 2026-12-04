package com.inmobiliaria.access_control_service.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.access_control_service.domain.RoleDocument;
import com.inmobiliaria.access_control_service.domain.RoleType;
import com.inmobiliaria.access_control_service.dto.response.ApiResponse;
import com.inmobiliaria.access_control_service.dto.response.ResponseFactory;
import com.inmobiliaria.access_control_service.exception.AccessDeniedException;
import com.inmobiliaria.access_control_service.exception.GlobalExceptionHandler;
import com.inmobiliaria.access_control_service.repository.RoleRepository;
import com.inmobiliaria.access_control_service.service.PermissionCatalogService;
import com.inmobiliaria.access_control_service.service.RoleService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authorization.AuthorizationDeniedException;

class SecurityControlsTest {

  @Test
  void initDefaultRoles_seedsSeguridadRoleEvenWhenOtherRolesExist() {
    RoleRepository roleRepository = mock(RoleRepository.class);
    PermissionCatalogService catalogService = mock(PermissionCatalogService.class);
    when(roleRepository.count()).thenReturn(4L);
    when(roleRepository.findByCode("SEGURIDAD")).thenReturn(Optional.empty());
    when(roleRepository.save(any(RoleDocument.class))).thenAnswer(inv -> inv.getArgument(0));

    RoleService roleService = new RoleService(roleRepository, catalogService);
    roleService.initDefaultRoles();

    ArgumentCaptor<RoleDocument> captor = ArgumentCaptor.forClass(RoleDocument.class);
    verify(roleRepository).save(captor.capture());
    RoleDocument saved = captor.getValue();
    assertThat(saved.getCode()).isEqualTo("SEGURIDAD");
    assertThat(saved.getType()).isEqualTo(RoleType.SYSTEM);
    assertThat(saved.getPermissions())
        .anyMatch(p -> "audit".equals(p.getResource()) && "read".equals(p.getAction()));
  }

  @Test
  void internalTokenFilter_rejectsDirectRequestsWithoutValidToken() throws Exception {
    InternalTokenFilter filter =
        new InternalTokenFilter(
            "expected-secret", new ObjectMapper().findAndRegisterModules(), new ResponseFactory());

    MockHttpServletRequest invalidReq = new MockHttpServletRequest("GET", "/roles/list");
    MockHttpServletResponse invalidResp = new MockHttpServletResponse();
    filter.doFilter(invalidReq, invalidResp, new MockFilterChain());
    assertThat(invalidResp.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());

    MockHttpServletRequest validReq = new MockHttpServletRequest("GET", "/roles/list");
    validReq.addHeader(InternalTokenFilter.INTERNAL_TOKEN_HEADER, "expected-secret");
    MockHttpServletResponse validResp = new MockHttpServletResponse();
    filter.doFilter(validReq, validResp, new MockFilterChain());
    assertThat(validResp.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  @Test
  void globalExceptionHandler_returns403ForAuthorizationAndAccessDenied() {
    GlobalExceptionHandler handler = new GlobalExceptionHandler(new ResponseFactory());

    ResponseEntity<ApiResponse<Void>> springAuthDenied =
        handler.handleAccessDenied(new AuthorizationDeniedException("Access Denied"));
    assertThat(springAuthDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

    ResponseEntity<ApiResponse<Void>> customDenied =
        handler.handleAccessDenied(new AccessDeniedException("Permiso denegado"));
    assertThat(customDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(customDenied.getBody()).isNotNull();
    assertThat(customDenied.getBody().getMessage()).contains("Permiso denegado");
  }
}
