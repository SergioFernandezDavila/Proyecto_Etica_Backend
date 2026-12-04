package com.inmobiliaria.identity_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.inmobiliaria.identity_service.client.NotificationClient;
import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.SecurityAlert;
import com.inmobiliaria.identity_service.dto.response.AuditIntegrityResponse;
import com.inmobiliaria.identity_service.repository.AuditLogRepository;
import com.inmobiliaria.identity_service.repository.SecurityAlertRepository;
import com.inmobiliaria.identity_service.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

class AuditServiceTest {

  private AuditLogRepository auditLogRepository;
  private SecurityAlertRepository securityAlertRepository;
  private AuditService auditService;
  private List<AuditLog> store;

  @BeforeEach
  void setUp() {
    store = new ArrayList<>();
    auditLogRepository = mock(AuditLogRepository.class);
    securityAlertRepository = mock(SecurityAlertRepository.class);
    UserRepository userRepository = mock(UserRepository.class);
    MongoTemplate mongoTemplate = mock(MongoTemplate.class);
    NotificationClient notificationClient = mock(NotificationClient.class);

    when(auditLogRepository.findTopByOrderBySequenceNumberDesc())
        .thenAnswer(
            inv -> store.isEmpty() ? Optional.empty() : Optional.of(store.get(store.size() - 1)));
    when(auditLogRepository.save(any(AuditLog.class)))
        .thenAnswer(
            inv -> {
              AuditLog log = inv.getArgument(0);
              if (log.getId() == null) {
                log.setId("id-audit-" + (store.size() + 1));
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
            userRepository,
            mongoTemplate,
            notificationClient,
            "test-hmac-secret",
            2,
            10);
  }

  @Test
  void record_chainsWithHmacSha256AndVerifiesIntegrity() {
    AuditLog first =
        auditService.record(
            AuditLog.builder()
                .action("USER_LOGIN")
                .userId("u1")
                .userEmail("u1@inmob.com")
                .performedBy("u1")
                .performedByEmail("u1@inmob.com")
                .details("Login exitoso")
                .ipAddress("127.0.0.1")
                .status("SUCCESS")
                .timestamp(Instant.now())
                .build());

    AuditLog second =
        auditService.record(
            AuditLog.builder()
                .action("USER_ROLE_ASSIGN")
                .userId("u2")
                .userEmail("u2@inmob.com")
                .performedBy("admin-1")
                .performedByEmail("admin@inmob.com")
                .details("Rol asignado")
                .ipAddress("127.0.0.1")
                .status("SUCCESS")
                .timestamp(Instant.now())
                .build());

    assertThat(first.getSequenceNumber()).isEqualTo(1L);
    assertThat(first.getPreviousHash()).isEqualTo(AuditService.GENESIS_HASH);
    assertThat(second.getSequenceNumber()).isEqualTo(2L);
    assertThat(second.getPreviousHash()).isEqualTo(first.getHash());

    AuditIntegrityResponse integrity = auditService.verifyIntegrity();
    assertThat(integrity.valid()).isTrue();
    assertThat(integrity.verifiedRecords()).isEqualTo(2);
  }

  @Test
  void verifyIntegrity_detectsTamperingAndEmitsAlert() {
    auditService.record(
        AuditLog.builder()
            .action("USER_CREATE")
            .userId("u2")
            .userEmail("u2@inmob.com")
            .performedBy("admin-1")
            .details("Creación")
            .ipAddress("127.0.0.1")
            .status("SUCCESS")
            .build());

    store.get(0).setStatus("FAILURE");

    AuditIntegrityResponse integrity = auditService.verifyIntegrity();
    assertThat(integrity.valid()).isFalse();
    assertThat(integrity.issues()).hasSize(1);
    verify(securityAlertRepository, atLeastOnce()).save(any(SecurityAlert.class));
  }

  @Test
  void criticalFailure_emitsAlertAndExportsCsvSafely() {
    auditService.record(
        AuditLog.builder()
            .action("USER_ROLE_ASSIGN")
            .userId("u1")
            .userEmail("u1@inmob.com")
            .performedBy("u1")
            .details("+MALICIOUS()")
            .ipAddress("192.168.1.50")
            .status("FAILURE")
            .build());

    verify(securityAlertRepository, atLeastOnce()).save(any(SecurityAlert.class));

    String csv =
        new String(auditService.exportCsv(null, null, null, null, null), StandardCharsets.UTF_8);
    assertThat(csv)
        .contains("id,sequenceNumber,timestamp,action,status,userId,userEmail")
        .contains("USER_ROLE_ASSIGN,FAILURE")
        .contains("'+MALICIOUS()");
  }
}
