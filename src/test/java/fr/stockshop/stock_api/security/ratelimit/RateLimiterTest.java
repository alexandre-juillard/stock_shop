package fr.stockshop.stock_api.security.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RateLimiterTest {

  private final MutableClock clock = new MutableClock();
  private final RateLimiter limiter = new RateLimiter(true, clock);

  @Test
  void allowsUpToLimitThenRefusesWithRetryDelay() {
    for (int i = 0; i < 3; i++) {
      assertThat(limiter.tryAcquire("k", 3, Duration.ofMinutes(1)).allowed()).isTrue();
    }

    RateLimiter.Decision refused = limiter.tryAcquire("k", 3, Duration.ofMinutes(1));
    assertThat(refused.allowed()).isFalse();
    assertThat(refused.retryAfterSeconds()).isBetween(1L, 60L);
  }

  @Test
  void windowResetsAfterItsDuration() {
    for (int i = 0; i < 4; i++) {
      limiter.tryAcquire("k", 3, Duration.ofMinutes(1));
    }
    clock.advance(Duration.ofSeconds(61));

    assertThat(limiter.tryAcquire("k", 3, Duration.ofMinutes(1)).allowed()).isTrue();
  }

  @Test
  void keysAreIndependent() {
    for (int i = 0; i < 4; i++) {
      limiter.tryAcquire("a", 3, Duration.ofMinutes(1));
    }

    assertThat(limiter.tryAcquire("b", 3, Duration.ofMinutes(1)).allowed()).isTrue();
  }

  @Test
  void disabledLimiterAlwaysAllows() {
    RateLimiter disabled = new RateLimiter(false, clock);
    for (int i = 0; i < 100; i++) {
      assertThat(disabled.tryAcquire("k", 1, Duration.ofMinutes(1)).allowed()).isTrue();
    }
  }

  @Test
  void purgeRemovesExpiredWindowsOnly() {
    limiter.tryAcquire("court", 3, Duration.ofSeconds(10));
    limiter.tryAcquire("long", 3, Duration.ofHours(1));
    clock.advance(Duration.ofMinutes(1));

    limiter.purgeExpiredWindows();

    assertThat(limiter.trackedKeys()).isEqualTo(1);
  }

  private static final class MutableClock extends Clock {
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
