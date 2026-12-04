package com.inmobiliaria.api_gateway.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.api_gateway.config.InternalProperties;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import com.inmobiliaria.api_gateway.service.PermissionService.PermissionCheckResult;
import com.inmobiliaria.api_gateway.service.PermissionService.PermissionEntryDto;
import com.inmobiliaria.api_gateway.service.PermissionService.RouteRule;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class PermissionServiceTest {

  private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

  private PermissionService createService(List<PermissionEntryDto> grantedPermissions) {
    ExchangeFunction exchangeFunction =
        request -> {
          assertThat(request.headers().getFirst(PermissionService.INTERNAL_TOKEN_HEADER))
              .isEqualTo("test-internal-token");
          ApiResponse<List<PermissionEntryDto>> body =
              new ApiResponse<>(true, "ok", grantedPermissions, null, null);
          try {
            String json = objectMapper.writeValueAsString(body);
            return Mono.just(
                ClientResponse.create(HttpStatus.OK)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .body(json)
                    .build());
          } catch (Exception e) {
            return Mono.error(e);
          }
        };

    WebClient.Builder builder = WebClient.builder().exchangeFunction(exchangeFunction);
    return new PermissionService(
        builder, new InternalProperties("test-internal-token"), "http://ACCESS-CONTROL-SERVICE");
  }

  @Test
  void resolveRule_mapsModulesAndDeniesUnmappedRoutes() {
    PermissionService service = createService(List.of());

    RouteRule auditRule = service.resolveRule(HttpMethod.GET, "/api/v1/roles/audit/export");
    assertThat(auditRule).isNotNull();
    assertThat(auditRule.module()).isEqualTo("audit");
    assertThat(auditRule.action()).isEqualTo("read");

    RouteRule propCreate = service.resolveRule(HttpMethod.POST, "/api/v1/properties");
    assertThat(propCreate).isNotNull();
    assertThat(propCreate.module()).isEqualTo("properties");
    assertThat(propCreate.action()).isEqualTo("create");

    RouteRule selfService = service.resolveRule(HttpMethod.GET, "/api/v1/roles/me/permissions");
    assertThat(selfService).isNotNull();
    assertThat(selfService.authenticatedOnly()).isTrue();

    RouteRule unknownRoute = service.resolveRule(HttpMethod.GET, "/api/v1/unknown/secret");
    assertThat(unknownRoute).isNull();
  }

  @Test
  void checkPermission_allowsWhenMatrixGrantsPermissionAndDeniesOtherwise() {
    PermissionService service =
        createService(
            List.of(
                new PermissionEntryDto("audit", "read", "ANY", "MAC"),
                new PermissionEntryDto("properties", "read", "ANY", "RBAC")));

    PermissionCheckResult auditRead =
        service.checkPermission("SEGURIDAD", HttpMethod.GET, "/api/v1/users/audit/verify").block();
    assertThat(auditRead).isNotNull();
    assertThat(auditRead.allowed()).isTrue();

    PermissionCheckResult propDelete =
        service.checkPermission("SEGURIDAD", HttpMethod.DELETE, "/api/v1/properties/123").block();
    assertThat(propDelete).isNotNull();
    assertThat(propDelete.allowed()).isFalse();

    PermissionCheckResult unmapped =
        service.checkPermission("ADMIN", HttpMethod.GET, "/api/v1/non-existent").block();
    assertThat(unmapped).isNotNull();
    assertThat(unmapped.allowed()).isFalse();
  }
}
