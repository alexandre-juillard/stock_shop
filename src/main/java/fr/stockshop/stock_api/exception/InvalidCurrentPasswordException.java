package fr.stockshop.stock_api.exception;

/** Mot de passe actuel absent ou incorrect lors d'une action sensible sur le compte. */
public class InvalidCurrentPasswordException extends ApiException {

  public InvalidCurrentPasswordException() {
    super(400, "error.auth.currentPasswordInvalid");
  }
}
