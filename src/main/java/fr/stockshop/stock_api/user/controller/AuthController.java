package fr.stockshop.stock_api.user.controller;

import fr.stockshop.stock_api.exception.InvalidCodeChallengeException;
import fr.stockshop.stock_api.user.dto.AuthResponse;
import fr.stockshop.stock_api.user.dto.ConfirmEmailRequest;
import fr.stockshop.stock_api.user.dto.ForgotPasswordRequest;
import fr.stockshop.stock_api.user.dto.LinkDecisionRequest;
import fr.stockshop.stock_api.user.dto.LoginRequest;
import fr.stockshop.stock_api.user.dto.LoginResponse;
import fr.stockshop.stock_api.user.dto.LogoutRequest;
import fr.stockshop.stock_api.user.dto.OAuth2ExchangeRequest;
import fr.stockshop.stock_api.user.dto.OAuth2LoginOutcome;
import fr.stockshop.stock_api.user.dto.RefreshTokenRequest;
import fr.stockshop.stock_api.user.dto.RegisterRequest;
import fr.stockshop.stock_api.user.dto.ResendConfirmationRequest;
import fr.stockshop.stock_api.user.dto.ResetPasswordRequest;
import fr.stockshop.stock_api.user.service.AuthenticationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentification", description = "Inscription, connexion et gestion des jetons JWT")
public class AuthController {

  private final AuthenticationService authenticationService;

  @PostMapping("/register")
  @Operation(
      summary =
          "Créer un compte utilisateur (inactif jusqu'à confirmation par email). Réponse identique si"
              + " l'adresse a déjà un compte : son titulaire est alors prévenu par email")
  public ResponseEntity<Void> register(@Valid @RequestBody RegisterRequest request) {
    authenticationService.register(request);
    return ResponseEntity.status(HttpStatus.ACCEPTED).build();
  }

  @PostMapping("/confirm-email")
  @Operation(summary = "Activer un compte à partir du token de confirmation reçu par email")
  public ResponseEntity<Void> confirmEmail(@Valid @RequestBody ConfirmEmailRequest request) {
    authenticationService.confirmEmail(request);
    return ResponseEntity.ok().build();
  }

  @PostMapping("/resend-confirmation")
  @Operation(summary = "Renvoyer un nouvel email de confirmation de compte")
  public ResponseEntity<Void> resendConfirmation(
      @Valid @RequestBody ResendConfirmationRequest request) {
    authenticationService.resendConfirmation(request);
    return ResponseEntity.ok().build();
  }

  @PostMapping("/login")
  @Operation(summary = "S'authentifier et obtenir un access token + refresh token")
  public ResponseEntity<LoginResponse> login(
      @Valid @RequestBody LoginRequest request,
      @RequestHeader(value = "User-Agent", required = false) String userAgent) {
    return ResponseEntity.ok(authenticationService.login(request, userAgent));
  }

  @PostMapping("/refresh")
  @Operation(summary = "Échanger un refresh token valide contre une nouvelle paire de jetons")
  public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
    return ResponseEntity.ok(authenticationService.refresh(request));
  }

  @PostMapping("/logout")
  @Operation(
      summary =
          "Révoquer un refresh token (déconnexion) et désenregistrer le jeton push de l'appareil")
  public ResponseEntity<Void> logout(@Valid @RequestBody LogoutRequest request) {
    authenticationService.logout(request.refreshToken(), request.pushToken());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/forgot-password")
  @Operation(summary = "Demander un email de réinitialisation de mot de passe")
  public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
    authenticationService.forgotPassword(request);
    return ResponseEntity.ok().build();
  }

  @PostMapping("/reset-password")
  @Operation(summary = "Choisir un nouveau mot de passe à partir du token reçu par email")
  public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
    authenticationService.resetPassword(request);
    return ResponseEntity.ok().build();
  }

  @PostMapping("/oauth2/link-decision")
  @Operation(
      summary =
          "Confirmer ou refuser la liaison d'un compte Google à un compte local existant de même email")
  public ResponseEntity<LoginResponse> resolveOAuth2LinkDecision(
      @Valid @RequestBody LinkDecisionRequest request,
      @RequestHeader(value = "User-Agent", required = false) String userAgent) {
    return ResponseEntity.ok(authenticationService.resolveOAuth2LinkDecision(request, userAgent));
  }

  @GetMapping("/oauth2/google")
  @Operation(
      summary =
          "Rediriger (302) vers la page de consentement Google. Exige code_challenge : empreinte"
              + " S256 (base64url) du secret PKCE de l'app")
  public ResponseEntity<Void> redirectToGoogle(
      @RequestParam(name = "code_challenge", required = false) String codeChallenge) {
    // Spring Security intercepte la requête et redirige vers Google dès que code_challenge est
    // valide (voir GoogleOnlyAuthorizationRequestResolver) : on n'arrive ici que dans le cas
    // contraire.
    throw new InvalidCodeChallengeException();
  }

  @GetMapping("/oauth2/callback")
  @Operation(
      summary =
          "Callback Google : crée/relie le compte puis redirige vers le deep link de l'app mobile avec un code d'échange")
  public ResponseEntity<Void> oauth2Callback() {
    throw new UnsupportedOperationException("Géré par Spring Security, jamais appelé directement");
  }

  @PostMapping("/oauth2/exchange")
  @Operation(
      summary =
          "Échanger le code reçu via le deep link mobile, avec le secret PKCE, contre les jetons (ou"
              + " une demande de liaison de compte)")
  public ResponseEntity<Object> exchangeOAuth2Code(
      @Valid @RequestBody OAuth2ExchangeRequest request) {
    OAuth2LoginOutcome outcome =
        authenticationService.exchangeOAuth2Code(request.code(), request.codeVerifier());
    return ResponseEntity.ok(outcome.requiresLink() ? outcome.linkRequired() : outcome.tokens());
  }
}
