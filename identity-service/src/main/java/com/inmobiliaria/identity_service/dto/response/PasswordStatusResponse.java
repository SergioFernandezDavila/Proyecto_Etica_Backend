package com.inmobiliaria.identity_service.dto.response;

import java.time.Instant;

public record PasswordStatusResponse(
    Instant passwordChangedAt,
    Instant passwordExpiresAt,
    long passwordAgeDays,
    long daysUntilExpiration,
    boolean expiringSoon,
    boolean expired,
    boolean temporaryPassword,
    boolean mustChangePassword) {}
