package com.inmobiliaria.visit_calendar_service.dto;

import jakarta.validation.constraints.NotBlank;

public record RegistrarResultadoRequest(
    @NotBlank String resultado, String observaciones, Double mileage) {}
