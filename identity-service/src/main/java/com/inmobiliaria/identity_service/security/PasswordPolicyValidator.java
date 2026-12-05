package com.inmobiliaria.identity_service.security;

import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.exception.ValidationException;
import java.security.SecureRandom;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PasswordPolicyValidator {

  private final BCryptPasswordEncoder passwordEncoder;

  private static final int MIN_LENGTH = 12;
  private static final Set<String> COMMON_PASSWORDS =
      Set.of(
          "password12345",
          "password1234!",
          "password123!",
          "admin12345678",
          "admin123456!",
          "administrator1!",
          "123456789012",
          "123456789012!",
          "qwertyuiopas",
          "qwerty123456!",
          "inmobiliaria12",
          "inmobiliaria2026!",
          "welcome123456",
          "welcome12345!",
          "contrasena123",
          "contrasena123!",
          "cambiamela123!",
          "temporal1234!");

  public void validate(String newPassword, UserDocument user) {
    if (newPassword == null || newPassword.length() < MIN_LENGTH) {
      throw new ValidationException(
          "La contraseña debe tener al menos " + MIN_LENGTH + " caracteres.");
    }

    boolean hasUpper = newPassword.chars().anyMatch(Character::isUpperCase);
    boolean hasLower = newPassword.chars().anyMatch(Character::isLowerCase);
    boolean hasDigit = newPassword.chars().anyMatch(Character::isDigit);
    boolean hasSpecial =
        newPassword.chars().anyMatch(ch -> "!@#$%^&*()-_=+[]{}|;:,.<>?".indexOf(ch) >= 0);

    if (!hasUpper || !hasLower || !hasDigit || !hasSpecial) {
      throw new ValidationException(
          "La contraseña debe contener al menos una mayúscula, una minúscula, un número y un carácter especial.");
    }

    String lowerPass = newPassword.toLowerCase();
    if (COMMON_PASSWORDS.contains(lowerPass) || isWeakPattern(lowerPass)) {
      throw new ValidationException("La contraseña es demasiado común o trivial.");
    }

    if (user != null) {
      if (user.getEmailNormalized() != null && user.getEmailNormalized().contains("@")) {
        String emailUser =
            user.getEmailNormalized().substring(0, user.getEmailNormalized().indexOf('@'));
        if (emailUser.length() >= 4 && lowerPass.contains(emailUser)) {
          throw new ValidationException(
              "La contraseña no puede contener parte de su correo electrónico.");
        }
      }
      if (user.getFirstName() != null
          && user.getFirstName().trim().length() >= 4
          && lowerPass.contains(user.getFirstName().trim().toLowerCase())) {
        throw new ValidationException("La contraseña no puede contener su nombre.");
      }
      if (user.getLastName() != null
          && user.getLastName().trim().length() >= 4
          && lowerPass.contains(user.getLastName().trim().toLowerCase())) {
        throw new ValidationException("La contraseña no puede contener su apellido.");
      }

      // Impedir reutilizar la contraseña actual
      if (user.getPasswordHash() != null
          && passwordEncoder.matches(newPassword, user.getPasswordHash())) {
        throw new ValidationException(
            "La nueva contraseña no puede ser igual a la contraseña actual.");
      }

      // Validación de histórico de las últimas 5 contraseñas
      if (user.getPreviousPasswordHashes() != null) {
        for (String oldHash : user.getPreviousPasswordHashes()) {
          if (passwordEncoder.matches(newPassword, oldHash)) {
            throw new ValidationException(
                "No se puede reutilizar ninguna de las últimas 5 contraseñas.");
          }
        }
      }
    }
  }

  private static final Set<String> BANNED_WORDS =
      Set.of(
          "password",
          "passw0rd",
          "p@ssword",
          "p@ssw0rd",
          "admin",
          "administrator",
          "qwerty",
          "asdfgh",
          "zxcvbn",
          "welcome",
          "bienvenid",
          "contrasena",
          "contraseña",
          "inmobiliaria",
          "letmein",
          "iloveyou",
          "changeme",
          "cambiame",
          "temporal",
          "secret",
          "football",
          "monkey",
          "dragon",
          "master",
          "login",
          "abc123",
          "osi#seguridad");

  private static final String[] SEQUENCES = {
    "0123456789", "abcdefghijklmnopqrstuvwxyz", "qwertyuiop", "asdfghjkl", "zxcvbnm"
  };

  /** Rechaza palabras prohibidas, caracteres repetidos y secuencias triviales (A07). */
  private boolean isWeakPattern(String lowerPass) {
    for (String word : BANNED_WORDS) {
      if (lowerPass.contains(word)) {
        return true;
      }
    }
    // 4 o más caracteres idénticos consecutivos (ej. aaaa, 1111)
    for (int i = 0; i + 3 < lowerPass.length(); i++) {
      char c = lowerPass.charAt(i);
      if (lowerPass.charAt(i + 1) == c
          && lowerPass.charAt(i + 2) == c
          && lowerPass.charAt(i + 3) == c) {
        return true;
      }
    }
    // secuencias de 5 o más caracteres (12345, abcde, qwert), en ambos sentidos
    for (String seq : SEQUENCES) {
      String rev = new StringBuilder(seq).reverse().toString();
      for (int i = 0; i + 5 <= seq.length(); i++) {
        String part = seq.substring(i, i + 5);
        if (lowerPass.contains(part)) {
          return true;
        }
      }
      for (int i = 0; i + 5 <= rev.length(); i++) {
        if (lowerPass.contains(rev.substring(i, i + 5))) {
          return true;
        }
      }
    }
    return false;
  }

  public String generateCompliantPassword() {
    String candidate;
    do {
      candidate = generateRandomPassword();
    } while (isWeakPattern(candidate.toLowerCase()));
    return candidate;
  }

  private String generateRandomPassword() {
    String uppers = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    String lowers = "abcdefghijkmnpqrstuvwxyz";
    String digits = "23456789";
    String specials = "!@#$%&*-_+=";
    String all = uppers + lowers + digits + specials;

    SecureRandom random = new SecureRandom();
    StringBuilder sb = new StringBuilder();
    sb.append(uppers.charAt(random.nextInt(uppers.length())));
    sb.append(lowers.charAt(random.nextInt(lowers.length())));
    sb.append(digits.charAt(random.nextInt(digits.length())));
    sb.append(specials.charAt(random.nextInt(specials.length())));

    for (int i = 4; i < 14; i++) {
      sb.append(all.charAt(random.nextInt(all.length())));
    }

    char[] chars = sb.toString().toCharArray();
    for (int i = chars.length - 1; i > 0; i--) {
      int j = random.nextInt(i + 1);
      char temp = chars[i];
      chars[i] = chars[j];
      chars[j] = temp;
    }
    return new String(chars);
  }
}
