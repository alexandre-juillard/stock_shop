package fr.stockshop.stock_api.common.util;

import java.util.Locale;

/**
 * Forme canonique des adresses email : sans espaces autour et en minuscules. Appliquée à toute
 * adresse entrante pour qu'une même boîte mail ne puisse jamais correspondre à deux comptes ({@code
 * Alice@x.fr} et {@code alice@x.fr}), ni contourner la liaison de compte OAuth2 par email.
 */
public final class EmailNormalizer {

  private EmailNormalizer() {}

  public static String normalize(String email) {
    return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
  }
}
