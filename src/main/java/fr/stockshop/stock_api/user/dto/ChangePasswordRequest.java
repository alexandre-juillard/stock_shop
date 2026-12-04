package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.validation.PasswordMaxBytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Changement de mot de passe depuis l'application : le mot de passe actuel est exigé. */
public record ChangePasswordRequest(
    @NotBlank(message = "{validation.currentPassword.required}") String currentPassword,
    @NotBlank(message = "{validation.password.required}")
        @Size(min = 8, message = "{validation.password.size}")
        @PasswordMaxBytes
        String newPassword) {

  // Ne jamais exposer les mots de passe en clair dans les logs
  @Override
  public String toString() {
    return "ChangePasswordRequest[currentPassword=***, newPassword=***]";
  }
}
