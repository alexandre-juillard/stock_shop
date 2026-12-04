package fr.stockshop.stock_api.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Longueur maximale d'un mot de passe, en octets UTF-8. BCrypt ignore tout ce qui dépasse 72 octets
 * : sans cette limite, deux mots de passe longs partageant le même début seraient interchangeables,
 * et l'utilisateur croirait sa phrase de passe entièrement prise en compte.
 */
@Documented
@Constraint(validatedBy = PasswordMaxBytesValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface PasswordMaxBytes {

  /** Limite de BCrypt. */
  int BCRYPT_MAX_BYTES = 72;

  String message() default "{validation.password.tooLong}";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
