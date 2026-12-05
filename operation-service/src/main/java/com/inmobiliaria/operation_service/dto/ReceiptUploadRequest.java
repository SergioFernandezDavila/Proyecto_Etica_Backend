package com.inmobiliaria.operation_service.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class ReceiptUploadRequest {

  @NotNull(message = "Payment amount is required.")
  @DecimalMin(value = "0.01", message = "Amount must be greater than zero.")
  private BigDecimal amount;

  @NotBlank(message = "Currency is required.")
  @Size(min = 3, max = 3, message = "Currency must be a 3-character ISO 4217 code (e.g. USD, BOB).")
  private String currency;

  @NotNull(message = "Payment date is required.")
  private LocalDateTime paymentDate;

  @NotBlank(message = "Concept is required.")
  @Size(max = 255, message = "Concept cannot exceed 255 characters.")
  private String concept;
}
