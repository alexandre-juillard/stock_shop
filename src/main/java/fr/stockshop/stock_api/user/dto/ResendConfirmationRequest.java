package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ResendConfirmationRequest(
    @NotBlank(message = "{validation.email.required}")
        @Email(message = "{validation.email.invalid}")
        String email) {
  public ResendConfirmationRequest {
    email = EmailNormalizer.normalize(email);
  }
}
