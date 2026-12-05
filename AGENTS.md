# Contexto de Arquitectura: Sistema de Gestión Inmobiliaria (Backend)

## Stack y Estándares
- **Runtime:** Java 21, Spring Boot 3.5.14, Spring Security 6, Spring Cloud (Eureka + Gateway), MongoDB 8.3.11, Maven 3.9.12.
- **Principios:** Clean Code, SOLID, separación estricta `Controller -> Service -> Repository/Client`, seguridad *fail-closed* y cero invención de contratos o endpoints.

## Microservicios
- `service-registry` (Eureka), `api-gateway` (`StripPrefix=2`), `identity-service` (JWT, 2FA con `2FA_PRE_AUTH` 5 min, ReCaptcha v3, ciclo de contraseñas), `user-service`, `access-control-service` (fuente única de verdad RBAC/MAC/DAC), `property-service` (**plantilla de seguridad funcional**), `contract-service`, `operation-service`, `visit-calendar-service`, `notification-service` (MailHog).

## Reglas Invariantes de Seguridad
1. **Catálogo oficial de recursos (`access_control_db`):** `users`, `properties`, `visits`, `operations`, `contracts`, `vehicles`, `audit`, `reports`, `notifications`, `auth`.
2. **Acciones y alcances:** Acciones canónicas en minúsculas (`create`, `read`, `update`, `delete`, más `login` en `auth`). Jerarquía `ScopeType`: `NONE (0) < OWN (1) < ASSIGNED (2) < MATCHED (3) < ANY (4)`.
3. **Clientes Feign internos:** Apuntar a `/roles/me/permissions` (sin `/api/v1` porque el Gateway aplica `StripPrefix=2`), enviando `X-Auth-User-Id` y `X-Auth-Roles` (sin prefijo `ROLE_`). Si el servicio usa `StandardApiResponseDecoder`, el método Feign retorna directamente `List<EffectivePermissionDto>` (nunca `ApiResponse<...>`).
4. **Evaluación en servicios:** `@EnableMethodSecurity` + `@Component("perm")` (`PermissionEvaluatorService`) con caché TTL de 15s (`15_000L`), bypass `X-Internal-Call: true` (header que `api-gateway` debe sanitizar en peticiones externas) y filtrado de registros por `ScopeType` en consultas/mutaciones.
5. **Mutaciones sensibles en `access-control-service`:** Requieren header `X-Confirm-Sensitive-Action: CONFIRMED`.
6. **Política de contraseñas:** Mínimo 12 caracteres (mayúscula, minúscula, número y símbolo), histórico de últimas 5 contraseñas y desactivación automática a los 90 días con reactivación vía correo de reseteo enviado por un Administrador.