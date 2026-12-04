package com.inmobiliaria.identity_service.repository;

import com.inmobiliaria.identity_service.domain.UserSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserSessionRepository extends MongoRepository<UserSession, String> {

  List<UserSession> findByRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(Instant now);

  List<UserSession> findByUserIdAndRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
      String userId, Instant now);

  List<UserSession> findByUserIdAndRevokedFalse(String userId);

  Optional<UserSession> findByRefreshTokenAndRevokedFalse(String refreshToken);
}
