package com.inmobiliaria.contract_service.model;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "contract_versions")
public class ContractVersion {

  @Id private String id;

  @Indexed private String operationId;

  private Integer versionNumber;

  private String content;

  private String title;

  private String changeDescription;

  private String authorId;

  private String authorName;

  private String authorRole;

  private LocalDateTime createdAt;

  private String status;
}
