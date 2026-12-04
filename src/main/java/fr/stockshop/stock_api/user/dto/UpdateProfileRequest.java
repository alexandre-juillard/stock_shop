package fr.stockshop.stock_api.user.dto;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Modification du profil (champs fournis uniquement). Changer d'adresse email exige le mot de passe
 * actuel ({@code currentPassword}) : l'email sert à réinitialiser le mot de passe, un jeton d'accès
 * volé ne doit donc pas permettre de le remplacer.
 */
public record UpdateProfileRequest(
    @Size(max = 100, message = "{validation.firstName.size}") String firstName,
    @Size(max = 100, message = "{validation.lastName.size}") String lastName,
    @Email(message = "{validation.email.invalid}") String email,
    String currentPassword) {

  public UpdateProfileRequest {
    email = EmailNormalizer.normalize(email);
  }

  // Ne jamais exposer le mot de passe en clair dans les logs
  @Override
  public String toString() {
    return "UpdateProfileRequest[firstName="
        + firstName
        + ", lastName="
        + lastName
        + ", email="
        + email
        + ", currentPassword=***]";
  }
}
