package com.inmobiliaria.property_service.dto.response;

import java.util.Map;

public record InventoryMetricsResponse(
    int totalPropertiesAnalyzed,
    int totalSoldProperties,
    int totalRetiredProperties,
    int totalActiveProperties,
    double averageDaysInInventory,
    double medianDaysInInventory,
    double percentile25,
    double percentile75,
    double percentile95,
    double minDaysInInventory,
    double maxDaysInInventory,
    Map<String, TypeMetrics> metricsByPropertyType,
    Map<String, OperationMetrics> metricsByOperationType,
    Map<String, ZoneMetrics> metricsByZone,
    String operationTypeFilter,
    String zoneFilter,
    String propertyTypeFilter) {

  public record TypeMetrics(
      int count,
      int soldCount,
      int retiredCount,
      double averageDays,
      double medianDays,
      double percentile75Days) {}

  public record OperationMetrics(
      int count,
      int soldCount,
      int retiredCount,
      double averageDays,
      double medianDays,
      double percentile75Days) {}

  public record ZoneMetrics(
      int count,
      int soldCount,
      int retiredCount,
      double averageDays,
      double medianDays,
      double percentile75Days) {}
}
