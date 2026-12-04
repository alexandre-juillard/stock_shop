package fr.stockshop.stock_api.user.repository;

import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.entity.UserSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {

  Optional<UserSession> findByTokenHash(String tokenHash);

  void deleteByUser(User user);

  /** Révoque toutes les sessions de l'utilisateur sauf celle indiquée (l'appareil en cours). */
  void deleteByUserAndIdNot(User user, UUID keptSessionId);

  boolean existsByIdAndExpiresAtAfter(UUID id, Instant now);
}
