package com.inmobiliaria.access_control_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.inmobiliaria.access_control_service.domain.AuditLog;
import com.inmobiliaria.access_control_service.domain.SecurityAlert;
import com.inmobiliaria.access_control_service.dto.response.AuditIntegrityResponse;
import com.inmobiliaria.access_control_service.repository.AuditLogRepository;
import com.inmobiliaria.access_control_service.repository.SecurityAlertRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.web.client.RestTemplate;

class AuditServiceTest {

  private AuditLogRepository auditLogRepository;
  private SecurityAlertRepository securityAlertRepository;
  private MongoTemplate mongoTemplate;
  private AuditService auditService;
  private List<AuditLog> store;

  @BeforeEach
  void setUp() {
    store = new ArrayList<>();
    auditLogRepository = mock(AuditLogRepository.class);
    securityAlertRepository = mock(SecurityAlertRepository.class);
    mongoTemplate = mock(MongoTemplate.class);
    RestTemplate restTemplate = mock(RestTemplate.class);

    when(auditLogRepository.findTopByOrderBySequenceNumberDesc())
        .thenAnswer(
            inv -> store.isEmpty() ? Optional.empty() : Optional.of(store.get(store.size() - 1)));
    when(auditLogRepository.save(any(AuditLog.class)))
        .thenAnswer(
            inv -> {
              AuditLog log = inv.getArgument(0);
              if (log.getId() == null) {
                log.setId("audit-" + (store.size() + 1));
              }
              store.add(log);
              return log;
            });
    when(auditLogRepository.findAllByOrderBySequenceNumberAscTimestampAsc())
        .thenAnswer(inv -> store);
    when(mongoTemplate.find(any(Query.class), org.mockito.ArgumentMatchers.eq(AuditLog.class)))
        .thenAnswer(inv -> store);

    auditService =
        new AuditService(
            auditLogRepository,
            securityAlertRepository,
            mongoTemplate,
            restTemplate,
            "test-hmac-secret",
            "test-internal-token",
            2,
            10);
  }

  @Test
  void record_chainsWithHmacSha256AndVerifiesIntegrity() {
    AuditLog first =
        auditService.record(
            AuditLog.builder()
                .action("ROLE_CREATE")
                .roleId("r1")
                .roleCode("CUSTOM_1")
                .performedBy("admin-1")
                .performedByEmail("admin@inmob.com")
                .details("Rol creado")
                .ipAddress("127.0.0.1")
                .status("SUCCESS")
                .timestamp(Instant.now())
                .build());

    AuditLog second =
        auditService.record(
            AuditLog.builder()
                .action("ROLE_UPDATE")
                .roleId("r1")
                .roleCode("CUSTOM_1")
                .performedBy("admin-1")
                .performedByEmail("admin@inmob.com")
                .details("Rol actualizado")
                .ipAddress("127.0.0.1")
                .status("SUCCESS")
                .timestamp(Instant.now())
                .build());

    assertThat(first.getSequenceNumber()).isEqualTo(1L);
    assertThat(first.getPreviousHash()).isEqualTo(AuditService.GENESIS_HASH);
    assertThat(first.getHash()).hasSize(64);

    assertThat(second.getSequenceNumber()).isEqualTo(2L);
    assertThat(second.getPreviousHash()).isEqualTo(first.getHash());
    assertThat(second.getHash()).hasSize(64);

    AuditIntegrityResponse integrity = auditService.verifyIntegrity();
    assertThat(integrity.valid()).isTrue();
    assertThat(integrity.totalRecords()).isEqualTo(2);
    assertThat(integrity.verifiedRecords()).isEqualTo(2);
    assertThat(integrity.issues()).isEmpty();
  }

  @Test
  void verifyIntegrity_detectsTamperingAndEmitsSecurityAlert() {
    auditService.record(
        AuditLog.builder()
            .action("ROLE_CREATE")
            .roleId("r1")
            .roleCode("CUSTOM_1")
            .performedBy("admin-1")
            .performedByEmail("admin@inmob.com")
            .details("Original")
            .ipAddress("127.0.0.1")
            .status("SUCCESS")
            .build());

    // Tamper stored record
    store.get(0).setDetails("Tampered details");

    AuditIntegrityResponse integrity = auditService.verifyIntegrity();
    assertThat(integrity.valid()).isFalse();
    assertThat(integrity.issues()).isNotEmpty();
    verify(securityAlertRepository, atLeastOnce()).save(any(SecurityAlert.class));
  }

  @Test
  void recordFailure_emitsAlertAndExportCsvNeutralizesFormulas() {
    auditService.record(
        AuditLog.builder()
            .action("ROLE_DELETE")
            .roleId("rol_admin")
            .roleCode("ADMIN")
            .performedBy("user-2")
            .performedByEmail("attacker@inmob.com")
            .details("=CMD('calc')")
            .ipAddress("10.0.0.5")
            .status("FAILURE")
            .build());

    verify(securityAlertRepository, atLeastOnce()).save(any(SecurityAlert.class));

    String csv =
        new String(
            auditService.exportCsv(null, null, null, null, null, null), StandardCharsets.UTF_8);
    assertThat(csv)
        .contains("id,sequenceNumber,timestamp,action,status,roleId,roleCode")
        .contains("ROLE_DELETE,FAILURE")
        .contains("'=CMD('calc')");
  }
}
