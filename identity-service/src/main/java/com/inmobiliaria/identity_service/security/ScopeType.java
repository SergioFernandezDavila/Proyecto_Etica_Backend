package com.inmobiliaria.identity_service.security;

public enum ScopeType {
  NONE(0),
  OWN(1),
  ASSIGNED(2),
  MATCHED(3),
  ANY(4);

  private final int level;

  ScopeType(int level) {
    this.level = level;
  }

  public int getLevel() {
    return level;
  }

  public boolean isWiderThan(ScopeType other) {
    if (other == null) {
      return true;
    }
    return this.level > other.level;
  }

  public static ScopeType fromString(String value) {
    if (value == null || value.trim().isEmpty()) {
      return NONE;
    }
    try {
      return ScopeType.valueOf(value.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      return NONE;
    }
  }
}
