package com.inmobiliaria.notification_service.domain;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "notifications")
@CompoundIndexes({
  @CompoundIndex(
      name = "idx_recipient_channel_created",
      def = "{'recipientId':1, 'channel':1, 'createdAt':-1}"),
  @CompoundIndex(name = "idx_recipient_readStatus", def = "{'recipientId':1, 'readStatus':1}")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationDocument {
  @Id private String id;
  private String recipientId;
  private String type;
  private String channel;
  private String subject;
  private String content;
  private NotificationStatus status;
  private String errorMessage;
  private Integer retryCount;
  private LocalDateTime createdAt;
  private Instant sentAt;
  private InteractionType interactionType;
  private List<String> involvedUserIds;
  private Instant deliveredAt;
  private Instant readAt;
  @Builder.Default private boolean readStatus = false;
  private Map<String, Object> details;
}
