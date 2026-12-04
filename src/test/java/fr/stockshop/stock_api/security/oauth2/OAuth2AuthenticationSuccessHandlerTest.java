package fr.stockshop.stock_api.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import fr.stockshop.stock_api.user.service.AuthenticationService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.util.ReflectionTestUtils;

class OAuth2AuthenticationSuccessHandlerTest {

  private final AuthenticationService authenticationService = mock(AuthenticationService.class);
  private final OAuth2ExchangeCodeService exchangeCodeService =
      mock(OAuth2ExchangeCodeService.class);

  @Test
  void unverifiedGoogleEmailIsRejectedWithoutTouchingAccounts() throws Exception {
    OAuth2AuthenticationSuccessHandler handler =
        new OAuth2AuthenticationSuccessHandler(authenticationService, exchangeCodeService);
    ReflectionTestUtils.setField(handler, "mobileRedirectUri", "stockshop://oauth2/callback");
    MockHttpServletResponse response = new MockHttpServletResponse();

    handler.onAuthenticationSuccess(
        new MockHttpServletRequest(), response, googleAuthentication(false));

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
        new MockHttpServletRequest(), response, googleAuthentication(null));

    assertThat(response.getRedirectedUrl()).contains("error=email_not_verified");
    verifyNoInteractions(authenticationService);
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
