package fr.stockshop.stock_api.user.controller;

import fr.stockshop.stock_api.common.validation.PasswordMaxBytesValidator;
import fr.stockshop.stock_api.exception.ApiException;
import fr.stockshop.stock_api.user.dto.ConfirmEmailRequest;
import fr.stockshop.stock_api.user.dto.ResetPasswordRequest;
import fr.stockshop.stock_api.user.service.AuthenticationService;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Pages HTML ouvertes depuis les liens des emails (activation du compte, nouveau mot de passe).
 * Servies par l'API elle-même pour fonctionner quel que soit l'appareil sur lequel l'email est lu,
 * sans dépendre d'un frontend web ni d'un deep link vers l'application mobile.
 */
@Hidden
@Controller
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountPageController {

  static final int LONGUEUR_MINIMALE_MOT_DE_PASSE = 8;

  private static final String VUE_MESSAGE = "account/message";
  private static final String VUE_NOUVEAU_MOT_DE_PASSE = "account/reset-password";

  private final AuthenticationService authenticationService;

  @GetMapping("/confirm")
  public String confirmerCompte(@RequestParam(defaultValue = "") String token, Model model) {
    try {
      authenticationService.confirmEmail(new ConfirmEmailRequest(token));
      return afficherMessage(
          model, true, "page.confirm.success.title", "page.confirm.success.body");
    } catch (ApiException ex) {
      return afficherMessage(model, false, "page.confirm.error.title", ex.getMessageCode());
    }
  }

  /**
   * Le lien envoyé par email porte le jeton dans le fragment ({@code #token=...}), que le
   * navigateur n'envoie jamais au serveur : il n'apparaît ni dans les logs d'accès ni dans ceux
   * d'un proxy. La page le recopie dans le formulaire, transmis en POST. {@code ?token=} reste
   * accepté pour les liens envoyés avant ce changement.
   */
  @GetMapping("/reset-password")
  public String afficherFormulaireMotDePasse(
      @RequestParam(defaultValue = "") String token, Model model) {
    model.addAttribute("token", token);
    return VUE_NOUVEAU_MOT_DE_PASSE;
  }

  @PostMapping("/reset-password")
  public String enregistrerMotDePasse(
      @RequestParam(defaultValue = "") String token,
      @RequestParam(defaultValue = "") String newPassword,
      @RequestParam(defaultValue = "") String passwordConfirmation,
      Model model) {
    String erreurSaisie = validerSaisie(newPassword, passwordConfirmation);
    if (erreurSaisie != null) {
      model.addAttribute("token", token);
      model.addAttribute("errorCode", erreurSaisie);
      return VUE_NOUVEAU_MOT_DE_PASSE;
    }

    try {
      authenticationService.resetPassword(new ResetPasswordRequest(token, newPassword));
      return afficherMessage(model, true, "page.reset.success.title", "page.reset.success.body");
    } catch (ApiException ex) {
      return afficherMessage(model, false, "page.reset.error.title", ex.getMessageCode());
    }
  }

  private String validerSaisie(String newPassword, String passwordConfirmation) {
    if (newPassword.length() < LONGUEUR_MINIMALE_MOT_DE_PASSE) {
      return "validation.password.size";
    }
    if (!PasswordMaxBytesValidator.fitsInBcrypt(newPassword)) {
      return "validation.password.tooLong";
    }
    if (!newPassword.equals(passwordConfirmation)) {
      return "page.reset.error.mismatch";
    }
    return null;
  }

  private String afficherMessage(
      Model model, boolean succes, String codeTitre, String codeMessage) {
    model.addAttribute("success", succes);
    model.addAttribute("titleCode", codeTitre);
    model.addAttribute("messageCode", codeMessage);
    return VUE_MESSAGE;
  }
}
