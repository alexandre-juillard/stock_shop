package fr.stockshop.stock_api.security.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limiteur de tentatives en mémoire, par fenêtre fixe : au plus {@code limit} appels par clé
 * (adresse IP + endpoint, ou email) sur la durée {@code window}. Suffisant pour une instance unique
 * de l'API ; les compteurs repartent de zéro au redémarrage.
 *
 * <p>Désactivable par {@code app.security.rate-limit.enabled=false} (profil de test).
 */
@Component
public class RateLimiter {

  private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
  private final boolean enabled;
  private final Clock clock;

  @Autowired
  public RateLimiter(@Value("${app.security.rate-limit.enabled:true}") boolean enabled) {
    this(enabled, Clock.systemUTC());
  }

  RateLimiter(boolean enabled, Clock clock) {
    this.enabled = enabled;
    this.clock = clock;
  }

  /** Comptabilise un appel pour cette clé et indique s'il reste sous la limite. */
  public Decision tryAcquire(String key, int limit, Duration window) {
    if (!enabled) {
      return Decision.ALLOWED;
    }
    long now = clock.millis();
    Window current =
        windows.compute(
            key,
            (k, existing) ->
                existing == null || now >= existing.resetAtMillis()
                    ? new Window(now + window.toMillis(), 1)
                    : new Window(existing.resetAtMillis(), existing.count() + 1));
    if (current.count() <= limit) {
      return Decision.ALLOWED;
    }
    long retryAfterSeconds = Math.max(1, (current.resetAtMillis() - now + 999) / 1000);
    return new Decision(false, retryAfterSeconds);
  }

  /** Purge périodique des fenêtres expirées, pour que la map ne grossisse pas indéfiniment. */
  @Scheduled(fixedDelayString = "PT10M")
  void purgeExpiredWindows() {
    long now = clock.millis();
    windows.values().removeIf(window -> now >= window.resetAtMillis());
  }

  int trackedKeys() {
    return windows.size();
  }

  private record Window(long resetAtMillis, int count) {}

  /** Résultat d'une tentative : autorisée, ou refusée avec le délai d'attente conseillé. */
  public record Decision(boolean allowed, long retryAfterSeconds) {
    static final Decision ALLOWED = new Decision(true, 0);
  }
}
