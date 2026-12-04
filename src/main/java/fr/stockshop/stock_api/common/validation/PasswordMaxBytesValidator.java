package fr.stockshop.stock_api.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.nio.charset.StandardCharsets;

public class PasswordMaxBytesValidator implements ConstraintValidator<PasswordMaxBytes, String> {

  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    return value == null || fitsInBcrypt(value);
  }

  /** Vrai si le mot de passe est entièrement pris en compte par BCrypt. */
  public static boolean fitsInBcrypt(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length <= PasswordMaxBytes.BCRYPT_MAX_BYTES;
  }
}
