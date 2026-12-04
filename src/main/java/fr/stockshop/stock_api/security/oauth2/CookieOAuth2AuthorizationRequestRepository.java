package fr.stockshop.stock_api.security.oauth2;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.SerializationUtils;

/**
 * Persiste la requête d'autorisation OAuth2 (state, nonce...) dans un cookie plutôt qu'en session
 * HTTP, afin de conserver une API stateless entre la redirection vers Google et le retour sur le
 * callback.
 *
 * <p>Le cookie est renvoyé par le client : son contenu n'est donc pas fiable. Il est signé par HMAC
 * (clé dérivée du secret JWT) et la signature est vérifiée <em>avant</em> toute désérialisation. Un
 * cookie fabriqué ou modifié n'est jamais désérialisé, ce qui écarte les attaques par
 * désérialisation Java (exécution de code via un objet piégé).
 */
@Component
public final class CookieOAuth2AuthorizationRequestRepository
    implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

  static final String COOKIE_NAME = "oauth2_auth_request";

  /**
   * Attribut de requête où la requête d'autorisation retirée du cookie reste accessible pendant le
   * traitement du retour de Google (le gestionnaire de succès y lit le challenge PKCE mobile).
   */
  static final String CONSUMED_AUTHORIZATION_REQUEST_ATTRIBUTE =
      CookieOAuth2AuthorizationRequestRepository.class.getName() + ".CONSUMED";

  private static final Duration COOKIE_MAX_AGE = Duration.ofMinutes(3);
  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final String SIGNATURE_SEPARATOR = ".";
  private static final byte[] KEY_DERIVATION_LABEL =
      "stock-api:oauth2-authorization-request-cookie".getBytes(StandardCharsets.UTF_8);

  private final byte[] signingKey;

  public CookieOAuth2AuthorizationRequestRepository(
      @Value("${security.jwt.secret}") String jwtSecret) {
    // Clé dédiée dérivée du secret JWT : un usage distinct ne réutilise jamais la même clé brute.
    this.signingKey = hmac(Base64.getDecoder().decode(jwtSecret), KEY_DERIVATION_LABEL);
  }

  @Override
  public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
    return findCookie(request).flatMap(this::verifyAndDeserialize).orElse(null);
  }

  @Override
  public void saveAuthorizationRequest(
      OAuth2AuthorizationRequest authorizationRequest,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (authorizationRequest == null) {
      deleteCookie(request, response);
      return;
    }
    writeCookie(request, response, serializeAndSign(authorizationRequest), COOKIE_MAX_AGE);
  }

  @Override
  public OAuth2AuthorizationRequest removeAuthorizationRequest(
      HttpServletRequest request, HttpServletResponse response) {
    OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
    deleteCookie(request, response);
    if (authorizationRequest != null) {
      request.setAttribute(CONSUMED_AUTHORIZATION_REQUEST_ATTRIBUTE, authorizationRequest);
    }
    return authorizationRequest;
  }

  private Optional<Cookie> findCookie(HttpServletRequest request) {
    if (request.getCookies() == null) {
      return Optional.empty();
    }
    return Arrays.stream(request.getCookies())
        .filter(cookie -> COOKIE_NAME.equals(cookie.getName()))
        .findFirst();
  }

  private void deleteCookie(HttpServletRequest request, HttpServletResponse response) {
    writeCookie(request, response, "", Duration.ZERO);
  }

  /**
   * SameSite=Lax : le retour depuis Google est une navigation de premier niveau (GET), le cookie
   * reste donc envoyé. Secure dès que la requête arrive en HTTPS.
   */
  private void writeCookie(
      HttpServletRequest request, HttpServletResponse response, String value, Duration maxAge) {
    ResponseCookie cookie =
        ResponseCookie.from(COOKIE_NAME, value)
            .path("/")
            .httpOnly(true)
            .secure(request.isSecure())
            .sameSite("Lax")
            .maxAge(maxAge)
            .build();
    response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
  }

  private String serializeAndSign(OAuth2AuthorizationRequest authorizationRequest) {
    byte[] payload = SerializationUtils.serialize(authorizationRequest);
    Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
    return encoder.encodeToString(payload)
        + SIGNATURE_SEPARATOR
        + encoder.encodeToString(hmac(signingKey, payload));
  }

  /**
   * Un cookie absent de signature, mal formé ou dont la signature ne correspond pas est traité
   * comme absent : Spring Security lève alors une OAuth2AuthenticationException standard ("état
   * corrompu") plutôt qu'une erreur 500.
   */
  @SuppressWarnings("deprecation")
  private Optional<OAuth2AuthorizationRequest> verifyAndDeserialize(Cookie cookie) {
    try {
      String value = cookie.getValue();
      int separatorIndex = value.indexOf(SIGNATURE_SEPARATOR);
      if (separatorIndex <= 0) {
        return Optional.empty();
      }
      Base64.Decoder decoder = Base64.getUrlDecoder();
      byte[] payload = decoder.decode(value.substring(0, separatorIndex));
      byte[] signature = decoder.decode(value.substring(separatorIndex + 1));
      if (!MessageDigest.isEqual(hmac(signingKey, payload), signature)) {
        return Optional.empty();
      }
      // Contenu produit et signé par cette API : la désérialisation ne porte que sur nos données.
      return Optional.ofNullable(
          (OAuth2AuthorizationRequest) SerializationUtils.deserialize(payload));
    } catch (RuntimeException e) {
      return Optional.empty();
    }
  }

  private static byte[] hmac(byte[] key, byte[] data) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
      return mac.doFinal(data);
    } catch (GeneralSecurityException e) {
      // HmacSHA256 est garanti disponible dans toute JVM standard.
      throw new IllegalStateException("Algorithme HMAC indisponible : " + HMAC_ALGORITHM, e);
    }
  }
}
