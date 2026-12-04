package fr.stockshop.stock_api.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import fr.stockshop.stock_api.user.dto.OAuth2LoginOutcome;
import fr.stockshop.stock_api.user.service.AuthenticationService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.util.ReflectionTestUtils;

class OAuth2AuthenticationSuccessHandlerTest {

  private final AuthenticationService authenticationService = mock(AuthenticationService.class);
  private final OAuth2ExchangeCodeService exchangeCodeService =
      mock(OAuth2ExchangeCodeService.class);

  private static final String CODE_CHALLENGE =
      MobilePkce.challengeOf("verificateur-pkce-de-test-suffisamment-long-0123456789");

  @Test
  void unverifiedGoogleEmailIsRejectedWithoutTouchingAccounts() throws Exception {
    OAuth2AuthenticationSuccessHandler handler =
        new OAuth2AuthenticationSuccessHandler(authenticationService, exchangeCodeService);
    ReflectionTestUtils.setField(handler, "mobileRedirectUri", "stockshop://oauth2/callback");
    MockHttpServletResponse response = new MockHttpServletResponse();

    handler.onAuthenticationSuccess(
        callbackRequest(CODE_CHALLENGE), response, googleAuthentication(false));

    assertThat(response.getRedirectedUrl())
        .isEqualTo("stockshop://oauth2/callback?error=email_not_verified");
    verifyNoInteractions(authenticationService, exchangeCodeService);
  }

  @Test
  void missingEmailVerifiedClaimIsTreatedAsUnverified() throws Exception {
    OAuth2AuthenticationSuccessHandler handler =
        new OAuth2AuthenticationSuccessHandler(authenticationService, exchangeCodeService);
    ReflectionTestUtils.setField(handler, "mobileRedirectUri", "stockshop://oauth2/callback");
    MockHttpServletResponse response = new MockHttpServletResponse();

    handler.onAuthenticationSuccess(
        callbackRequest(CODE_CHALLENGE), response, googleAuthentication(null));

    assertThat(response.getRedirectedUrl()).contains("error=email_not_verified");
    verifyNoInteractions(authenticationService);
  }

  @Test
  void callbackWithoutCodeChallengeIsRejectedWithoutTouchingAccounts() throws Exception {
    OAuth2AuthenticationSuccessHandler handler = handler();
    MockHttpServletResponse response = new MockHttpServletResponse();

    handler.onAuthenticationSuccess(
        new MockHttpServletRequest(), response, googleAuthentication(true));

    assertThat(response.getRedirectedUrl())
        .isEqualTo("stockshop://oauth2/callback?error=invalid_request");
    verifyNoInteractions(authenticationService, exchangeCodeService);
  }

  @Test
  void exchangeCodeIsBoundToTheCodeChallengeOfTheAuthorizationRequest() throws Exception {
    OAuth2AuthenticationSuccessHandler handler = handler();
    OAuth2LoginOutcome outcome = new OAuth2LoginOutcome(null, null);
    when(authenticationService.loginWithOAuth2(
            anyString(), anyString(), anyString(), any(), any(), any(), isNull()))
        .thenReturn(outcome);
    when(exchangeCodeService.create(outcome, CODE_CHALLENGE)).thenReturn("code-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    handler.onAuthenticationSuccess(
        callbackRequest(CODE_CHALLENGE), response, googleAuthentication(true));

    verify(exchangeCodeService).create(eq(outcome), eq(CODE_CHALLENGE));
    assertThat(response.getRedirectedUrl()).isEqualTo("stockshop://oauth2/callback?code=code-123");
  }

  private OAuth2AuthenticationSuccessHandler handler() {
    OAuth2AuthenticationSuccessHandler handler =
        new OAuth2AuthenticationSuccessHandler(authenticationService, exchangeCodeService);
    ReflectionTestUtils.setField(handler, "mobileRedirectUri", "stockshop://oauth2/callback");
    return handler;
  }

  /** Retour de Google : requête d'autorisation retirée du cookie, avec le challenge mobile. */
  private static MockHttpServletRequest callbackRequest(String codeChallenge) {
    OAuth2AuthorizationRequest authorizationRequest =
        OAuth2AuthorizationRequest.authorizationCode()
            .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
            .clientId("client-id")
            .redirectUri("http://localhost:8080/api/auth/oauth2/callback")
            .state("state")
            .attributes(
                attributes -> attributes.put(MobilePkce.CODE_CHALLENGE_ATTRIBUTE, codeChallenge))
            .build();
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(
        CookieOAuth2AuthorizationRequestRepository.CONSUMED_AUTHORIZATION_REQUEST_ATTRIBUTE,
        authorizationRequest);
    return request;
  }

  private static OAuth2AuthenticationToken googleAuthentication(Boolean emailVerified) {
    Map<String, Object> claims = new java.util.HashMap<>();
    claims.put("sub", "google-sub-123");
    claims.put("email", "victime@exemple.fr");
    if (emailVerified != null) {
      claims.put("email_verified", emailVerified);
    }
    OidcIdToken idToken =
        new OidcIdToken("id-token", Instant.now(), Instant.now().plusSeconds(60), claims);
    DefaultOidcUser user =
        new DefaultOidcUser(List.of(new SimpleGrantedAuthority("OIDC_USER")), idToken);
    return new OAuth2AuthenticationToken(user, user.getAuthorities(), "google");
  }
}
