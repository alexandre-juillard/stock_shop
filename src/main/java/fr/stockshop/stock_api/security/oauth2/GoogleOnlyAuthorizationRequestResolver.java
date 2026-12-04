package fr.stockshop.stock_api.security.oauth2;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

/**
 * Restreint le déclenchement du flux d'autorisation OAuth2 au seul GET /api/auth/oauth2/google.
 *
 * <p>Sans cela, le résolveur par défaut de Spring Security traite toute requête sous
 * /api/auth/oauth2/* comme une demande d'autorisation en interprétant le dernier segment comme un
 * registrationId, et lève une erreur si aucun provider ne correspond — ce qui casse nos propres
 * endpoints REST voisins (/api/auth/oauth2/callback, /api/auth/oauth2/link-decision).
 *
 * <p>Exige aussi le paramètre {@code code_challenge} de l'app mobile (voir {@link MobilePkce}) et
 * le conserve dans la requête d'autorisation, elle-même stockée dans le cookie signé jusqu'au
 * retour de Google. Sans challenge valide, le flux ne démarre pas (le contrôleur répond 400).
 */
@Component
public class GoogleOnlyAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

  private static final String AUTHORIZATION_REQUEST_BASE_URI = "/api/auth/oauth2";

  private final DefaultOAuth2AuthorizationRequestResolver delegate;
  private final RequestMatcher googleAuthorizationRequestMatcher =
      PathPatternRequestMatcher.pathPattern(
          HttpMethod.GET, AUTHORIZATION_REQUEST_BASE_URI + "/google");

  public GoogleOnlyAuthorizationRequestResolver(
      ClientRegistrationRepository clientRegistrationRepository) {
    this.delegate =
        new DefaultOAuth2AuthorizationRequestResolver(
            clientRegistrationRepository, AUTHORIZATION_REQUEST_BASE_URI);
  }

  @Override
  public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
    if (!googleAuthorizationRequestMatcher.matches(request)) {
      return null;
    }
    String codeChallenge = request.getParameter(MobilePkce.CODE_CHALLENGE_PARAMETER);
    if (!MobilePkce.isValidChallenge(codeChallenge)) {
      return null;
    }
    OAuth2AuthorizationRequest authorizationRequest = delegate.resolve(request);
    if (authorizationRequest == null) {
      return null;
    }
    return OAuth2AuthorizationRequest.from(authorizationRequest)
        .attributes(
            attributes -> attributes.put(MobilePkce.CODE_CHALLENGE_ATTRIBUTE, codeChallenge))
        .build();
  }

  @Override
  public OAuth2AuthorizationRequest resolve(
      HttpServletRequest request, String clientRegistrationId) {
    return delegate.resolve(request, clientRegistrationId);
  }
}
