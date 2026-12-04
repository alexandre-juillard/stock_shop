package fr.stockshop.stock_api.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Beans d'authentification isolés de {@link SecurityConfig} pour éviter toute dépendance circulaire
 * : {@code AuthenticationService} (utilisé par le succès de connexion OAuth2, lui-même injecté dans
 * {@link SecurityConfig}) a besoin de {@link PasswordEncoder} et {@link AuthenticationManager}.
 * L'{@link AuthenticationManager} est construit directement à partir de l'{@link
 * AuthenticationProvider} (et non via {@code AuthenticationConfiguration}), car cette dernière
 * déclenche la reconstruction de tout le graphe de sécurité, y compris {@link SecurityConfig},
 * recréant le cycle.
 */
@Configuration
@RequiredArgsConstructor
public class AuthenticationBeansConfig {

  private final UserDetailsService userDetailsService;

  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  public AuthenticationProvider authenticationProvider(PasswordEncoder passwordEncoder) {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder);
    // Par défaut, Spring vérifie que le compte est activé AVANT le mot de passe : « compte non
    // confirmé » (403) répondait alors à n'importe qui, révélant qu'un compte existe pour cette
    // adresse. Ce contrôle n'a lieu qu'une fois le mot de passe vérifié ; sinon, la réponse est la
    // même que pour une adresse inconnue (401). Les autres états (verrouillé, expiré) ne sont pas
    // utilisés par l'application.
    provider.setPreAuthenticationChecks(user -> {});
    provider.setPostAuthenticationChecks(
        user -> {
          if (!user.isEnabled()) {
            throw new DisabledException("Compte non activé");
          }
        });
    return provider;
  }

  @Bean
  public AuthenticationManager authenticationManager(
      AuthenticationProvider authenticationProvider) {
    return new ProviderManager(authenticationProvider);
  }
}
