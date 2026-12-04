package fr.stockshop.stock_api.security.jwt;

import fr.stockshop.stock_api.user.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * Génération et validation du jeton JWT d'accès. Chaque token porte au minimum : {@code sub}
 * (email), {@code userId}, {@code email}, {@code iat} et {@code exp} (AC-4 du ticket INF-003).
 *
 * <p>Le refresh token n'est pas un JWT : c'est un UUID aléatoire opaque, haché et persisté dans
 * {@code user_sessions} (voir {@code AuthenticationService}).
 *
 * <p>Le jeton d'accès porte aussi l'identifiant de cette session ({@code sid}) : le filtre JWT
 * vérifie qu'elle existe encore, si bien qu'une déconnexion, un changement de mot de passe ou une
 * suppression de compte l'invalident immédiatement, sans attendre son expiration.
 */
@Component
public class JwtService {

  private static final String SESSION_ID_CLAIM = "sid";

  @Value("${security.jwt.secret}")
  private String secretKey;

  @Value("${security.jwt.access-token-expiration}")
  private long accessTokenExpiration;

  public String generateAccessToken(User user, UUID sessionId) {
    return buildToken(user, sessionId, accessTokenExpiration, "access");
  }

  public String extractUsername(String token) {
    return extractClaim(token, Claims::getSubject);
  }

  /**
   * @return la session à laquelle le jeton est rattaché, ou {@code null} pour un jeton sans session
   *     (émis avant l'ajout de ce rattachement : il est alors refusé)
   */
  public UUID extractSessionId(String token) {
    String sessionId = extractClaim(token, claims -> claims.get(SESSION_ID_CLAIM, String.class));
    return sessionId == null ? null : UUID.fromString(sessionId);
  }

  public <T> T extractClaim(String token, Function<Claims, T> resolver) {
    Claims claims = extractAllClaims(token);
    return resolver.apply(claims);
  }

  public boolean isTokenValid(String token, UserDetails userDetails) {
    String username = extractUsername(token);
    return username.equals(userDetails.getUsername()) && !isTokenExpired(token);
  }

  public long getAccessTokenExpiration() {
    return accessTokenExpiration;
  }

  private boolean isTokenExpired(String token) {
    return extractClaim(token, Claims::getExpiration).before(new Date());
  }

  private String buildToken(User user, UUID sessionId, long expirationMillis, String type) {
    Instant now = Instant.now();

    Map<String, Object> claims = new HashMap<>();
    claims.put("userId", user.getId().toString());
    claims.put(SESSION_ID_CLAIM, sessionId.toString());
    claims.put("email", user.getEmail());
    claims.put("type", type);

    return Jwts.builder()
        .claims(claims)
        .id(UUID.randomUUID().toString())
        .subject(user.getUsername())
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plusMillis(expirationMillis)))
        .signWith(getSigningKey())
        .compact();
  }

  private Claims extractAllClaims(String token) {
    return Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
  }

  private SecretKey getSigningKey() {
    byte[] keyBytes = Decoders.BASE64.decode(secretKey);
    return Keys.hmacShaKeyFor(keyBytes);
  }
}
