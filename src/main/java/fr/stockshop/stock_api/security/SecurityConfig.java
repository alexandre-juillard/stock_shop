package fr.stockshop.stock_api.security;

import fr.stockshop.stock_api.security.jwt.JwtAuthenticationFilter;
import fr.stockshop.stock_api.security.oauth2.CookieOAuth2AuthorizationRequestRepository;
import fr.stockshop.stock_api.security.oauth2.GoogleOnlyAuthorizationRequestResolver;
import fr.stockshop.stock_api.security.oauth2.OAuth2AuthenticationFailureHandler;
import fr.stockshop.stock_api.security.oauth2.OAuth2AuthenticationSuccessHandler;
import fr.stockshop.stock_api.security.ratelimit.RateLimitFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/**
 * Configuration Spring Security : API stateless authentifiée par JWT. Les endpoints publics (auth,
 * documentation, santé) sont explicitement listés, tout le reste nécessite un token valide.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

  private static final String[] PUBLIC_ENDPOINTS = {
    "/api/auth/register",
    "/api/auth/login",
    "/api/auth/refresh",
    // La possession du refresh token suffit à révoquer sa session : la déconnexion différée (hors
    // ligne) est envoyée depuis l'écran de connexion, quand il n'y a plus de jeton d'accès.
    "/api/auth/logout",
    "/api/auth/confirm-email",
    "/api/auth/resend-confirmation",
    "/api/auth/forgot-password",
    "/api/auth/reset-password",
    "/api/auth/oauth2/**",
    "/account/**",
    "/api/health",
    "/actuator/health",
    "/actuator/health/**",
    "/actuator/info",
    "/v3/api-docs/**",
    "/swagger-ui/**",
    "/swagger-ui.html"
  };

  private final JwtAuthenticationFilter jwtAuthenticationFilter;
  private final RateLimitFilter rateLimitFilter;
  private final RequestLocaleFilter requestLocaleFilter;
  private final JwtAuthenticationEntryPoint authenticationEntryPoint;
  private final JwtAccessDeniedHandler accessDeniedHandler;
  private final AuthenticationProvider authenticationProvider;
  private final CookieOAuth2AuthorizationRequestRepository cookieAuthorizationRequestRepository;
  private final GoogleOnlyAuthorizationRequestResolver googleOnlyAuthorizationRequestResolver;
  private final OAuth2AuthenticationSuccessHandler oAuth2AuthenticationSuccessHandler;
  private final OAuth2AuthenticationFailureHandler oAuth2AuthenticationFailureHandler;

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) {
    http.csrf(AbstractHttpConfigurer::disable)
        // CORS désactivé : l'API n'est consommée que par l'app mobile native stock-mobile
        // (React Native/Expo), jamais par un navigateur — aucun usage web n'est prévu pour ce
        // projet. Le CORS étant une protection appliquée par les navigateurs (absente des clients
        // HTTP natifs), la conserver ouverte ("*") n'apporterait aucune fonctionnalité tout en
        // élargissant inutilement la surface d'attaque côté web.
        .cors(AbstractHttpConfigurer::disable)
        .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // Aucune adresse transmise aux sites tiers : les pages ouvertes depuis les emails
        // (/account/...) ne divulguent pas leur URL, ni un éventuel jeton qu'elle contiendrait.
        .headers(
            headers ->
                headers.referrerPolicy(
                    referrer ->
                        referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
        .authorizeHttpRequests(
            auth -> auth.requestMatchers(PUBLIC_ENDPOINTS).permitAll().anyRequest().authenticated())
        .exceptionHandling(
            ex ->
                ex.authenticationEntryPoint(authenticationEntryPoint)
                    .accessDeniedHandler(accessDeniedHandler))
        .authenticationProvider(authenticationProvider)
        // Flux OAuth2 Google (authorization code flow) : la requête d'autorisation (state/nonce)
        // est stockée dans un cookie plutôt qu'en session, l'API restant stateless. Le résolveur
        // personnalisé évite que /api/auth/oauth2/callback ou /api/auth/oauth2/link-decision ne
        // soient interprétés à tort comme une demande de démarrage du flux Google.
        .oauth2Login(
            oauth2 ->
                oauth2
                    .authorizationEndpoint(
                        endpoint ->
                            endpoint
                                .authorizationRequestRepository(
                                    cookieAuthorizationRequestRepository)
                                .authorizationRequestResolver(
                                    googleOnlyAuthorizationRequestResolver))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/auth/oauth2/callback"))
                    .successHandler(oAuth2AuthenticationSuccessHandler)
                    .failureHandler(oAuth2AuthenticationFailureHandler))
        .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterAfter(requestLocaleFilter, JwtAuthenticationFilter.class);

    return http.build();
  }
}
