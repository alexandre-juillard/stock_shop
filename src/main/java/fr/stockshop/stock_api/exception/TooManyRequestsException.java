package fr.stockshop.stock_api.exception;

/** Trop de tentatives sur une action sensible (connexion, envoi d'email...) : HTTP 429. */
public class TooManyRequestsException extends ApiException {

  public TooManyRequestsException() {
    super(429, "error.rateLimit.exceeded");
  }
}
