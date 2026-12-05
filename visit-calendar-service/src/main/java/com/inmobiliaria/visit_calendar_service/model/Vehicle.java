package com.inmobiliaria.visit_calendar_service.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "vehicles")
public class Vehicle {

  @Id private String id;

  private String licensePlate;

  private String brand;

  private String model;

  private int passengerCapacity;

  private VehicleStatus status;

  public enum VehicleStatus {
    AVAILABLE,
    IN_USE,
    MAINTENANCE
  }
}
