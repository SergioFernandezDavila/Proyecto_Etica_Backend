package com.inmobiliaria.api_gateway.filter;

import java.util.List;
import org.springframework.http.HttpHeaders;

/**
 * Centralized HTTP header constants and sanitization helpers for trust-boundary enforcement at the
 * API Gateway.
 */
public final class GatewayHeaders {

  public static final String X_AUTH_USER_ID = "X-Auth-User-Id";
  public static final String X_AUTH_ROLES = "X-Auth-Roles";
  public static final String X_AUTH_USER_EMAIL = "X-Auth-User-Email";
  public static final String X_INTERNAL_CALL = "X-Internal-Call";
  public static final String X_SERVICE_NAME = "X-Service-Name";
  public static final String X_ROLE_SYNC_SOURCE = "X-Role-Sync-Source";

  public static final List<String> UNTRUSTED_INBOUND_HEADERS =
      List.of(
          X_INTERNAL_CALL,
          X_SERVICE_NAME,
          X_ROLE_SYNC_SOURCE,
          X_AUTH_USER_ID,
          X_AUTH_ROLES,
          X_AUTH_USER_EMAIL,
          "X-Auth-User-Name",
          "X-Auth-User-Type",
          "X-Auth-Status",
          "X-User-Id",
          "X-User-Role",
          "X-User-Roles",
          "X-User-Name",
          "X-Agent-Id");

  private GatewayHeaders() {}

  public static void stripUntrustedHeaders(HttpHeaders headers) {
    UNTRUSTED_INBOUND_HEADERS.forEach(headers::remove);
  }
}
