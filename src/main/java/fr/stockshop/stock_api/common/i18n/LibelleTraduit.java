package fr.stockshop.stock_api.common.i18n;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

/**
 * Traduit les libellés de référence stockés en base (types et unités de quantité, catégorie par
 * défaut) dans la langue de la requête courante, avec repli sur la valeur stockée.
 */
@Component
public class LibelleTraduit {

  private final MessageSource messageSource;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification = "MessageSource est un bean Spring singleton partagé.")
  public LibelleTraduit(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  public String traduire(String cle, String valeurParDefaut) {
    return messageSource.getMessage(cle, null, valeurParDefaut, LocaleContextHolder.getLocale());
  }
}
