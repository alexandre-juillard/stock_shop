package fr.stockshop.stock_api.exception;

/**
 * Compte créé avec Google, sans mot de passe : il ne peut pas en définir un avec un simple jeton
 * d'accès (un jeton volé suffirait alors à ouvrir un accès permanent par mot de passe). Le lien «
 * mot de passe oublié », envoyé sur l'adresse du compte, permet d'en choisir un.
 */
public class NoPasswordSetException extends ApiException {

  public NoPasswordSetException() {
    super(400, "error.auth.noPasswordSet");
  }
}
