package com.inmobiliaria.identity_service.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.exception.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class PasswordPolicyValidatorTest {

  private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
  private final PasswordPolicyValidator validator = new PasswordPolicyValidator(encoder);

  @Test
  void acceptsStrongPassword() {
    assertDoesNotThrow(() -> validator.validate("Gt7#vLq2!xRm", null));
  }

  @Test
  void rejectsShortPassword() {
    assertThrows(ValidationException.class, () -> validator.validate("Aa1!short", null));
  }

  @Test
  void rejectsMissingCharacterClasses() {
    assertThrows(ValidationException.class, () -> validator.validate("alllowercase1234", null));
    assertThrows(ValidationException.class, () -> validator.validate("NoSpecialChar123", null));
  }

  @Test
  void rejectsCommonWordsAndPatterns() {
    assertThrows(ValidationException.class, () -> validator.validate("Password12345!", null));
    assertThrows(ValidationException.class, () -> validator.validate("Zq#Abcde4567", null));
    assertThrows(ValidationException.class, () -> validator.validate("Xk#9aaaaTm2!", null));
  }

  @Test
  void rejectsReuseOfLastFivePasswords() {
    UserDocument user = new UserDocument();
    user.setPreviousPasswordHashes(List.of(encoder.encode("Gt7#vLq2!xRm")));
    assertThrows(ValidationException.class, () -> validator.validate("Gt7#vLq2!xRm", user));
  }

  @Test
  void generatedPasswordsHaveRequiredComplexity() {
    for (int i = 0; i < 50; i++) {
      String generated = validator.generateCompliantPassword();
      assertDoesNotThrow(() -> validator.validate(generated, null), generated.length() + " chars");
    }
  }
}
