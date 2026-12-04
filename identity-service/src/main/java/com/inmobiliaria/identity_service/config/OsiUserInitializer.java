package com.inmobiliaria.identity_service.config;

import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.domain.UserStatus;
import com.inmobiliaria.identity_service.domain.UserType;
import com.inmobiliaria.identity_service.repository.UserRepository;
import com.inmobiliaria.identity_service.service.SequenceGeneratorService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OsiUserInitializer implements CommandLineRunner {

  private final UserRepository userRepository;
  private final BCryptPasswordEncoder passwordEncoder;
  private final SequenceGeneratorService sequenceGeneratorService;

  @Value("${app.osi.email:osi@inmobiliaria.com}")
  private String osiEmail;

  @Value("${app.osi.password:Osi#Seguridad2026!}")
  private String osiPassword;

  @Override
  public void run(String... args) {
    try {
      String normalized = osiEmail.trim().toLowerCase();
      if (userRepository.existsByEmailNormalized(normalized)) {
        return;
      }

      UserDocument osiUser =
          UserDocument.builder()
              .id(sequenceGeneratorService.generateUserId(UserType.ADMIN, true))
              .firstName("Oficial")
              .lastName("Seguridad OSI")
              .fullName("Oficial Seguridad OSI")
              .email(osiEmail)
              .emailNormalized(normalized)
              .passwordHash(passwordEncoder.encode(osiPassword))
              .userType(UserType.ADMIN)
              .status(UserStatus.ACTIVE)
              .temporaryPassword(false)
              .mustChangePassword(false)
              .passwordChangedAt(Instant.now())
              .passwordExpiresAt(Instant.now().plus(90, ChronoUnit.DAYS))
              .failedLoginAttempts(0)
              .mfaEnabled(false)
              .twoFactorEnabled(false)
              .previousPasswordHashes(new ArrayList<>())
              .primaryRoleIds(List.of("rol_osi"))
              .metadata(Map.of("createdVia", "system_osi_bootstrap"))
              .build();
      osiUser.setCreatedAt(Instant.now());
      osiUser.setUpdatedAt(Instant.now());
      osiUser.setCreatedBy("system");

      userRepository.save(osiUser);
      log.info("Usuario OSI inicializado: {} ({})", osiUser.getId(), normalized);
    } catch (Exception e) {
      log.warn("OSI user bootstrap skipped: {}", e.getMessage());
    }
  }
}
