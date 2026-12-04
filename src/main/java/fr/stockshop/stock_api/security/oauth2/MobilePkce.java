package fr.stockshop.stock_api.security.oauth2;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Lie le code d'échange remis à l'app mobile (via le deep link {@code stockshop://}) à l'instance
 * de l'app qui a démarré la connexion Google, sur le principe de PKCE (RFC 7636, méthode S256).
 *
 * <p>L'app tire un secret aléatoire ({@code code_verifier}), n'en transmet que l'empreinte SHA-256
 * ({@code code_challenge}) au démarrage du flux, puis présente le secret lors de l'échange du code.
 * Une autre application qui déclarerait le même schéma d'URL et intercepterait le deep link
 * obtiendrait le code, mais pas le secret : elle ne pourrait pas l'échanger contre des jetons.
 */
final class MobilePkce {

  /** Attribut de la requête d'autorisation OAuth2 (conservée dans le cookie signé). */
  static final String CODE_CHALLENGE_ATTRIBUTE = "mobile_code_challenge";

  /** Paramètre de GET /api/auth/oauth2/google transmis par l'app mobile. */
  static final String CODE_CHALLENGE_PARAMETER = "code_challenge";

  // S256 : SHA-256 (32 octets) encodé en base64url sans remplissage = 43 caractères.
  private static final Pattern CODE_CHALLENGE = Pattern.compile("^[A-Za-z0-9_-]{43}$");
  // RFC 7636 §4.1 : 43 à 128 caractères non réservés.
  private static final Pattern CODE_VERIFIER = Pattern.compile("^[A-Za-z0-9._~-]{43,128}$");

  private MobilePkce() {}

  static boolean isValidChallenge(String codeChallenge) {
    return codeChallenge != null && CODE_CHALLENGE.matcher(codeChallenge).matches();
  }

  /** Comparaison en temps constant de l'empreinte du secret présenté avec celle reçue au départ. */
  static boolean verifierMatchesChallenge(String codeVerifier, String codeChallenge) {
    if (codeVerifier == null
        || !CODE_VERIFIER.matcher(codeVerifier).matches()
        || !isValidChallenge(codeChallenge)) {
      return false;
    }
    byte[] expected = codeChallenge.getBytes(StandardCharsets.US_ASCII);
    byte[] actual = challengeOf(codeVerifier).getBytes(StandardCharsets.US_ASCII);
    return MessageDigest.isEqual(expected, actual);
  }

  static String challengeOf(String codeVerifier) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 indisponible", e);
    }
  }
}
