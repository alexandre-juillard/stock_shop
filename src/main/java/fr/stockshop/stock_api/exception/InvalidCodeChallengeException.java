package fr.stockshop.stock_api.exception;

import org.springframework.http.HttpStatus;

/** Connexion Google démarrée sans empreinte PKCE valide (paramètre {@code code_challenge}). */
public class InvalidCodeChallengeException extends ApiException {

  public InvalidCodeChallengeException() {
    super(HttpStatus.BAD_REQUEST.value(), "error.oauth2.codeChallengeInvalid");
  }
}
