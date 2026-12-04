package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import fr.stockshop.stock_api.common.validation.PasswordMaxBytes;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Requête d'inscription publique. Le rôle attribué est toujours {@code USER}. */
public record RegisterRequest(
    @NotBlank(message = "{validation.email.required}")
        @Email(message = "{validation.email.invalid}")
        String email,
    @NotBlank(message = "{validation.password.required}")
        @Size(min = 8, message = "{validation.password.size}")
        @PasswordMaxBytes
        String password,
    @NotBlank(message = "{validation.firstName.required}")
        @Size(max = 100, message = "{validation.firstName.size}")
        String firstName,
    @NotBlank(message = "{validation.lastName.required}")
        @Size(max = 100, message = "{validation.lastName.size}")
        String lastName) {
  public RegisterRequest {
    email = EmailNormalizer.normalize(email);
  }

  // Ne jamais exposer le mot de passe en clair dans les logs
  @Override
  public String toString() {
    return "RegisterRequest[email="
        + email
        + ", firstName="
        + firstName
        + ", lastName="
        + lastName
        + ", password=***]";
  }
}
