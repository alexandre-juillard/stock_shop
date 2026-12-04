package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank(message = "{validation.email.required}")
        @Email(message = "{validation.email.invalid}")
        String email,
    @NotBlank(message = "{validation.password.required}") String password,
    Boolean rememberMe) {
  public LoginRequest {
    email = EmailNormalizer.normalize(email);
  }

  /** Normalise l'absence de rememberMe (JSON omis) en {@code false} */
  public boolean isRememberMe() {
    return Boolean.TRUE.equals(rememberMe);
  }
}
