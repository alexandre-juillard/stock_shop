package fr.stockshop.stock_api.security.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import fr.stockshop.stock_api.exception.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite, par adresse IP, le nombre d'appels aux endpoints publics sensibles : connexion (force
 * brute), inscription et envois d'emails (inondation d'une boîte mail), jetons à usage unique
 * (essais en série). Au-delà, l'API répond 429 avec un en-tête {@code Retry-After}.
 *
 * <p>Complété par des limites par adresse email dans {@code AuthenticationService}, qui ne
 * dépendent pas de l'IP du client.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

  private static final Map<String, Rule> RULES_BY_PATH =
      Map.ofEntries(
          Map.entry("/api/auth/login", new Rule(10, Duration.ofMinutes(5))),
          Map.entry("/api/auth/register", new Rule(5, Duration.ofHours(1))),
          Map.entry("/api/auth/forgot-password", new Rule(5, Duration.ofMinutes(15))),
          Map.entry("/api/auth/resend-confirmation", new Rule(5, Duration.ofMinutes(15))),
          Map.entry("/api/auth/reset-password", new Rule(10, Duration.ofMinutes(15))),
          Map.entry("/api/auth/confirm-email", new Rule(20, Duration.ofMinutes(15))),
          Map.entry("/api/auth/refresh", new Rule(30, Duration.ofMinutes(5))),
          Map.entry("/api/auth/logout", new Rule(30, Duration.ofMinutes(5))),
          Map.entry("/api/auth/oauth2/exchange", new Rule(20, Duration.ofMinutes(5))),
          Map.entry("/api/auth/oauth2/link-decision", new Rule(20, Duration.ofMinutes(5))),
          // Mot de passe actuel exigé : empêche de le deviner avec un jeton d'accès volé.
          Map.entry("/api/users/me/password", new Rule(10, Duration.ofMinutes(15))),
          Map.entry("/account/confirm", new Rule(20, Duration.ofMinutes(15))),
          Map.entry("/account/reset-password", new Rule(20, Duration.ofMinutes(15))));

  private final RateLimiter rateLimiter;
  private final MessageSource messageSource;
  private final ObjectMapper objectMapper =
      new ObjectMapper()
          .registerModule(new JavaTimeModule())
          .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

  public RateLimitFilter(RateLimiter rateLimiter, MessageSource messageSource) {
    this.rateLimiter = rateLimiter;
    this.messageSource = messageSource;
  }

  @Override
  protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
    return !RULES_BY_PATH.containsKey(request.getRequestURI());
  }

  @Override
  protected void doFilterInternal(
      @NonNull HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {
    String path = request.getRequestURI();
    Rule rule = RULES_BY_PATH.get(path);
    RateLimiter.Decision decision =
        rateLimiter.tryAcquire(
            "ip:" + path + ":" + request.getRemoteAddr(), rule.limit(), rule.window());
    if (decision.allowed()) {
      filterChain.doFilter(request, response);
      return;
    }

    response.setStatus(429);
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(decision.retryAfterSeconds()));
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    ApiError error =
        new ApiError(
            Instant.now(),
            429,
            "Too Many Requests",
            messageSource.getMessage("error.rateLimit.exceeded", null, request.getLocale()),
            path,
            Map.of());
    objectMapper.writeValue(response.getWriter(), error);
  }

  private record Rule(int limit, Duration window) {}
}
