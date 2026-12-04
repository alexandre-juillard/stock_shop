package fr.stockshop.stock_api.security.oauth2;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.exception.InvalidExchangeCodeException;
import fr.stockshop.stock_api.security.TokenService;
import fr.stockshop.stock_api.user.dto.OAuth2LoginOutcome;
import fr.stockshop.stock_api.user.entity.OauthExchangeCode;
import fr.stockshop.stock_api.user.repository.OauthExchangeCodeRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Émet et consomme les codes d'échange à usage unique utilisés pour transmettre le résultat d'une
 * connexion OAuth2 (jetons, ou demande de liaison de compte) à l'app mobile via un deep link,
 * plutôt que d'inclure directement des jetons sensibles dans l'URL de redirection.
 *
 * <p>Le résultat est chiffré (AES-GCM) avec une clé dérivée du code lui-même, que la base ne
 * contient pas (elle n'en garde que l'empreinte) : une copie de la base ne permet pas de lire les
 * jetons en attente d'échange.
 */
@Service
@RequiredArgsConstructor
public class OAuth2ExchangeCodeService {

  private final OauthExchangeCodeRepository repository;
  private final TokenService tokenService;
  private static final String CIPHER = "AES/GCM/NoPadding";
  private static final int IV_LENGTH = 12;
  private static final int TAG_LENGTH_BITS = 128;

  /** Séparation de domaine : la clé diffère de l'empreinte SHA-256 du code stockée en base. */
  private static final String KEY_DERIVATION_PREFIX = "stock-api/oauth2-exchange-payload:";

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final SecureRandom secureRandom = new SecureRandom();

  @Value("${app.oauth2.exchange-code-expiration:2m}")
  private Duration exchangeCodeExpiration;

  /**
   * @param codeChallenge empreinte S256 du secret PKCE de l'app mobile (voir {@link MobilePkce}) :
   *     seul le détenteur de ce secret pourra consommer le code.
   */
  @Transactional
  public String create(OAuth2LoginOutcome outcome, String codeChallenge) {
    String rawCode = tokenService.generateToken();
    repository.save(
        OauthExchangeCode.builder()
            .codeHash(tokenService.hashToken(rawCode))
            .codeChallenge(codeChallenge)
            .payload(encrypt(serialize(outcome), rawCode))
            .expiresAt(Instant.now().plus(exchangeCodeExpiration))
            .build());
    return rawCode;
  }

  /**
   * Le code est à usage unique : il est supprimé dès sa première consommation, réussie ou non (un
   * mauvais secret PKCE le grille aussi, pour empêcher toute tentative répétée).
   */
  @Transactional(noRollbackFor = InvalidExchangeCodeException.class)
  public OAuth2LoginOutcome consume(String rawCode, String codeVerifier) {
    OauthExchangeCode entity =
        repository
            .findByCodeHash(tokenService.hashToken(rawCode))
            .orElseThrow(InvalidExchangeCodeException::new);
    repository.delete(entity);

    if (entity.getExpiresAt().isBefore(Instant.now())
        || !MobilePkce.verifierMatchesChallenge(codeVerifier, entity.getCodeChallenge())) {
      throw new InvalidExchangeCodeException();
    }
    return deserialize(decrypt(entity.getPayload(), rawCode));
  }

  private String encrypt(String plaintext, String rawCode) {
    try {
      byte[] iv = new byte[IV_LENGTH];
      secureRandom.nextBytes(iv);
      Cipher cipher = Cipher.getInstance(CIPHER);
      cipher.init(Cipher.ENCRYPT_MODE, keyFor(rawCode), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
      byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] stored = new byte[iv.length + ciphertext.length];
      System.arraycopy(iv, 0, stored, 0, iv.length);
      System.arraycopy(ciphertext, 0, stored, iv.length, ciphertext.length);
      return Base64.getEncoder().encodeToString(stored);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Impossible de chiffrer le résultat OAuth2", e);
    }
  }

  private String decrypt(String payload, String rawCode) {
    try {
      byte[] stored = Base64.getDecoder().decode(payload);
      if (stored.length <= IV_LENGTH) {
        throw new InvalidExchangeCodeException();
      }
      Cipher cipher = Cipher.getInstance(CIPHER);
      cipher.init(
          Cipher.DECRYPT_MODE,
          keyFor(rawCode),
          new GCMParameterSpec(TAG_LENGTH_BITS, stored, 0, IV_LENGTH));
      byte[] plaintext = cipher.doFinal(stored, IV_LENGTH, stored.length - IV_LENGTH);
      return new String(plaintext, StandardCharsets.UTF_8);
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      // Contenu altéré, ou enregistré avant le chiffrement : code inutilisable.
      throw new InvalidExchangeCodeException();
    }
  }

  private static SecretKeySpec keyFor(String rawCode) throws GeneralSecurityException {
    byte[] key =
        MessageDigest.getInstance("SHA-256")
            .digest((KEY_DERIVATION_PREFIX + rawCode).getBytes(StandardCharsets.UTF_8));
    return new SecretKeySpec(key, "AES");
  }

  private String serialize(OAuth2LoginOutcome outcome) {
    try {
      return objectMapper.writeValueAsString(outcome);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Impossible de sérialiser le résultat OAuth2", e);
    }
  }

  private OAuth2LoginOutcome deserialize(String payload) {
    try {
      return objectMapper.readValue(payload, OAuth2LoginOutcome.class);
    } catch (JsonProcessingException e) {
      throw new InvalidExchangeCodeException();
    }
  }
}
