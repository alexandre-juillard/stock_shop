package fr.stockshop.stock_api.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Échange du code reçu par deep link après la connexion Google. Le secret PKCE ({@code
 * codeVerifier}) prouve que l'appelant est l'app qui a démarré le flux.
 */
public record OAuth2ExchangeRequest(
    @NotBlank(message = "{validation.oauth2.codeRequired}") String code,
    @NotBlank(message = "{validation.oauth2.codeVerifierRequired}") String codeVerifier) {

  @Override
  public String toString() {
    return "OAuth2ExchangeRequest[code=***, codeVerifier=***]";
  }
}
