package com.inmobiliaria.identity_service.dto.response;

public record AuthResponse(
    String userId,
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresIn,
    boolean mustChangePassword,
    boolean requiresTwoFactor,
    String preAuthToken,
    Long passwordAgeDays,
    Long daysUntilPasswordExpiration,
    boolean passwordExpiringSoon) {

  public AuthResponse(
      String userId,
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      boolean mustChangePassword) {
    this(
        userId,
        accessToken,
        refreshToken,
        tokenType,
        expiresIn,
        mustChangePassword,
        false,
        null,
        null,
        null,
        false);
  }

  public AuthResponse(
      String userId,
      String accessToken,
      String refreshToken,
      String tokenType,
      long expiresIn,
      boolean mustChangePassword,
      Long passwordAgeDays,
      Long daysUntilPasswordExpiration,
      boolean passwordExpiringSoon) {
    this(
        userId,
        accessToken,
        refreshToken,
        tokenType,
        expiresIn,
        mustChangePassword,
        false,
        null,
        passwordAgeDays,
        daysUntilPasswordExpiration,
        passwordExpiringSoon);
  }

  public static AuthResponse requires2fa(String preAuthToken) {
    return new AuthResponse(
        null, null, null, "Bearer", 0L, false, true, preAuthToken, null, null, false);
  }

  public static AuthResponse requiresPasswordChange(String userId) {
    return new AuthResponse(userId, null, null, "Bearer", 0L, true, false, null, null, 0L, true);
  }
}
