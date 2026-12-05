package com.inmobiliaria.notification_service.repository;

import com.inmobiliaria.notification_service.domain.NotificationDocument;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

public interface NotificationRepository extends MongoRepository<NotificationDocument, String> {

  Page<NotificationDocument> findByRecipientId(String recipientId, Pageable pageable);

  Page<NotificationDocument> findByRecipientIdAndChannelOrderByCreatedAtDesc(
      String recipientId, String channel, Pageable pageable);

  @Query("{ 'recipientId': ?0, 'channel': 'IN_APP', 'readStatus': ?1 }")
  Page<NotificationDocument> findByRecipientIdAndReadStatus(
      String recipientId, boolean readStatus, Pageable pageable);
}
