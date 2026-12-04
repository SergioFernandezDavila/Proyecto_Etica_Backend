package com.inmobiliaria.identity_service.dto.response;

public record AuthResponse(
    String userId,
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresIn,
    boolean mustChangePassword,
    boolean requiresTwoFactor,
    String preAuthToken) {

  // Constructor para respuestas normales de login/refresh (6 parámetros)
  public AuthResponse(
      String userId,
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      boolean mustChangePassword) {
    this(userId, accessToken, refreshToken, tokenType, expiresIn, mustChangePassword, false, null);
  }

  // Constructor secundario de 7 parámetros para compatibilidad
  public AuthResponse(
      String userId,
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      boolean mustChangePassword,
      boolean requiresTwoFactor) {
    this(
        userId,
        accessToken,
        refreshToken,
        tokenType,
        expiresIn,
        mustChangePassword,
        requiresTwoFactor,
        null);
  }

  // Factoría estática para respuestas que requieren 2FA
  public static AuthResponse requires2fa(String preAuthToken) {
    return new AuthResponse(null, null, null, "Bearer", 0L, false, true, preAuthToken);
  }
}
