package fr.stockshop.stock_api.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.util.SerializationUtils;

class CookieOAuth2AuthorizationRequestRepositoryTest {

  private static final String SECRET =
      Base64.getEncoder().encodeToString("cle-de-test-de-32-octets-minimum!!".getBytes());

  private final CookieOAuth2AuthorizationRequestRepository repository =
      new CookieOAuth2AuthorizationRequestRepository(SECRET);

  @Test
  void savedRequestIsLoadedBackFromSignedCookie() {
    OAuth2AuthorizationRequest original = authorizationRequest("state-123");

    String cookieValue = saveAndReadCookieValue(original);

    OAuth2AuthorizationRequest loaded =
        repository.loadAuthorizationRequest(withCookie(cookieValue));
    assertThat(loaded).isNotNull();
    assertThat(loaded.getState()).isEqualTo("state-123");
  }

  @Test
  void codeChallengeSurvivesTheCookieAndIsExposedWhenTheRequestIsConsumed() {
    OAuth2AuthorizationRequest original =
        OAuth2AuthorizationRequest.from(authorizationRequest("state-pkce"))
            .attributes(attributes -> attributes.put(MobilePkce.CODE_CHALLENGE_ATTRIBUTE, "abc"))
            .build();
    MockHttpServletRequest callback = withCookie(saveAndReadCookieValue(original));

    OAuth2AuthorizationRequest removed =
        repository.removeAuthorizationRequest(callback, new MockHttpServletResponse());

    assertThat(removed).isNotNull();
    assertThat((String) removed.getAttribute(MobilePkce.CODE_CHALLENGE_ATTRIBUTE)).isEqualTo("abc");
    assertThat(
            callback.getAttribute(
                CookieOAuth2AuthorizationRequestRepository
                    .CONSUMED_AUTHORIZATION_REQUEST_ATTRIBUTE))
        .isSameAs(removed);
  }

  @Test
  void cookieIsHttpOnlyAndSameSiteLax() {
    MockHttpServletResponse response = new MockHttpServletResponse();
    repository.saveAuthorizationRequest(
        authorizationRequest("s"), new MockHttpServletRequest(), response);

    assertThat(response.getHeader(HttpHeaders.SET_COOKIE))
        .contains("HttpOnly")
        .contains("SameSite=Lax");
  }

  @Test
  void tamperedPayloadIsRejectedWithoutDeserialization() {
    String cookieValue = saveAndReadCookieValue(authorizationRequest("state-original"));
    String signature = cookieValue.substring(cookieValue.indexOf('.'));
    String forgedPayload =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(SerializationUtils.serialize(authorizationRequest("state-forge")));

    assertThat(repository.loadAuthorizationRequest(withCookie(forgedPayload + signature))).isNull();
  }

  @Test
  void unsignedLegacyCookieIsRejected() {
    String unsigned =
        Base64.getUrlEncoder()
            .encodeToString(SerializationUtils.serialize(authorizationRequest("state")));

    assertThat(repository.loadAuthorizationRequest(withCookie(unsigned))).isNull();
  }

  @Test
  void cookieSignedWithAnotherKeyIsRejected() {
    String otherSecret =
        Base64.getEncoder().encodeToString("une-autre-cle-secrete-de-32-octets".getBytes());
    CookieOAuth2AuthorizationRequestRepository otherRepository =
        new CookieOAuth2AuthorizationRequestRepository(otherSecret);
    MockHttpServletResponse response = new MockHttpServletResponse();
    otherRepository.saveAuthorizationRequest(
        authorizationRequest("state"), new MockHttpServletRequest(), response);

    assertThat(repository.loadAuthorizationRequest(withCookie(cookieValue(response)))).isNull();
  }

  @Test
  void garbageCookieIsTreatedAsAbsent() {
    assertThat(repository.loadAuthorizationRequest(withCookie("pas.du-base64-%%%"))).isNull();
  }

  private String saveAndReadCookieValue(OAuth2AuthorizationRequest request) {
    MockHttpServletResponse response = new MockHttpServletResponse();
    repository.saveAuthorizationRequest(request, new MockHttpServletRequest(), response);
    return cookieValue(response);
  }

  private static String cookieValue(MockHttpServletResponse response) {
    String header = response.getHeader(HttpHeaders.SET_COOKIE);
    assertThat(header).isNotNull();
    String prefix = CookieOAuth2AuthorizationRequestRepository.COOKIE_NAME + "=";
    return header.substring(prefix.length(), header.indexOf(';'));
  }

  private static MockHttpServletRequest withCookie(String value) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie(CookieOAuth2AuthorizationRequestRepository.COOKIE_NAME, value));
    return request;
  }

  private static OAuth2AuthorizationRequest authorizationRequest(String state) {
    return OAuth2AuthorizationRequest.authorizationCode()
        .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
        .clientId("client-id")
        .redirectUri("http://localhost:8080/api/auth/oauth2/callback")
        .state(state)
        .build();
  }
}
