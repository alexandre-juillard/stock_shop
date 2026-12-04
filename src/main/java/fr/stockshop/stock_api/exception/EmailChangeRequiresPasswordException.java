package fr.stockshop.stock_api.exception;

/**
 * Un compte sans mot de passe (créé via Google) ne peut pas changer d'adresse email : aucune
 * vérification de l'identité n'est possible. Il faut d'abord définir un mot de passe.
 */
public class EmailChangeRequiresPasswordException extends ApiException {

  public EmailChangeRequiresPasswordException() {
    super(400, "error.profile.emailChangeRequiresPassword");
  }
}
