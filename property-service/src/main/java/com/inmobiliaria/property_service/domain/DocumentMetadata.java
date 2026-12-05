package com.inmobiliaria.property_service.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocumentMetadata {

  private String id;
  private String documentType;
  private String originalFileName;
  private String objectKey;
  private String publicUrl;
  private Long fileSize;
  private String mimeType;
  private Instant uploadedAt;
  private String uploadedBy;
  private String uploadedByName;
  private DocumentStatus status;

  @Builder.Default private Set<String> accessPolicy = new HashSet<>();

  private Instant validUntil;

  public enum DocumentStatus {
    PENDING,
    ACTIVE,
    EXPIRED,
    REJECTED
  }

  public enum DocumentType {
    EXCLUSIVITY_CONTRACT,
    PROPERTY_IMAGE,
    ID_DOCUMENT,
  }
}
