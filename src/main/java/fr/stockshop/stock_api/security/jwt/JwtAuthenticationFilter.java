package fr.stockshop.stock_api.security.jwt;

import fr.stockshop.stock_api.user.repository.UserSessionRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Filtre lu à chaque requête : extrait le JWT de l'en-tête {@code Authorization}, le valide, et
 * peuple le {@link SecurityContextHolder} si le token est valide et que la session à laquelle il
 * est rattaché existe toujours (pas de déconnexion, de changement de mot de passe ni de suppression
 * du compte depuis son émission).
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private static final String AUTH_HEADER = "Authorization";
  private static final String BEARER_PREFIX = "Bearer ";

  /** Attribut de requête contenant l'identifiant de la session du jeton d'accès authentifié. */
  public static final String SESSION_ID_ATTRIBUTE = "stockshop.jwt.sessionId";

  private final JwtService jwtService;
  private final UserDetailsService userDetailsService;
  private final UserSessionRepository userSessionRepository;

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {

    String authHeader = request.getHeader(AUTH_HEADER);
    if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
      filterChain.doFilter(request, response);
      return;
    }

    String jwt = authHeader.substring(BEARER_PREFIX.length());

    try {
      String username = jwtService.extractUsername(jwt);
      if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
        UserDetails userDetails = userDetailsService.loadUserByUsername(username);
        UUID sessionId = jwtService.extractSessionId(jwt);
        if (jwtService.isTokenValid(jwt, userDetails) && isSessionActive(sessionId)) {
          request.setAttribute(SESSION_ID_ATTRIBUTE, sessionId);
          UsernamePasswordAuthenticationToken authToken =
              new UsernamePasswordAuthenticationToken(
                  userDetails, null, userDetails.getAuthorities());
          authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
          SecurityContextHolder.getContext().setAuthentication(authToken);
        }
      }
    } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
      // Token invalide, malformé, expiré ou utilisateur supprimé : la requête continue
      // non authentifiée, Spring Security renverra un 401 sur endpoint protégé.
      SecurityContextHolder.clearContext();
    }

    filterChain.doFilter(request, response);
  }

  private boolean isSessionActive(UUID sessionId) {
    return sessionId != null
        && userSessionRepository.existsByIdAndExpiresAtAfter(sessionId, Instant.now());
  }
}
