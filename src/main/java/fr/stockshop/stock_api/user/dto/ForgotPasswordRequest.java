package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequest(
    @NotBlank(message = "{validation.email.required}")
        @Email(message = "{validation.email.invalid}")
        String email) {
  public ForgotPasswordRequest {
    email = EmailNormalizer.normalize(email);
  }
}
