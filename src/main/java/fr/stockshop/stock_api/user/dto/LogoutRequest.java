package fr.stockshop.stock_api.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Déconnexion : révoque la session du refresh token et, si l'app le transmet, désenregistre le
 * jeton push de l'appareil. Sans cela, l'appareil continuerait de recevoir les notifications du
 * compte après la déconnexion (y compris si quelqu'un d'autre s'y connecte ensuite hors ligne).
 */
public record LogoutRequest(
    @NotBlank(message = "{validation.refreshToken.required}") String refreshToken,
    @Size(max = 512) String pushToken) {

  @Override
  public String toString() {
    return "LogoutRequest[refreshToken=***, pushToken="
        + (pushToken == null ? "null" : "***")
        + "]";
  }
}
