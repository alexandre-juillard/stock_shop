package fr.stockshop.stock_api.user.service;

import fr.stockshop.stock_api.common.storage.AvatarStorageService;
import fr.stockshop.stock_api.exception.EmailAlreadyExistsException;
import fr.stockshop.stock_api.exception.EmailChangeRequiresPasswordException;
import fr.stockshop.stock_api.exception.InvalidCurrentPasswordException;
import fr.stockshop.stock_api.exception.NoPasswordSetException;
import fr.stockshop.stock_api.exception.UnsupportedLocaleException;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.user.dto.AvatarResponse;
import fr.stockshop.stock_api.user.dto.UpdateLocaleRequest;
import fr.stockshop.stock_api.user.dto.UpdateProfileRequest;
import fr.stockshop.stock_api.user.dto.UpdateSettingsRequest;
import fr.stockshop.stock_api.user.dto.UserProfileResponse;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.mapper.UserMapper;
import fr.stockshop.stock_api.user.repository.UserRepository;
import fr.stockshop.stock_api.user.repository.UserSessionRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** Gère les préférences et le profil du compte connecté. */
@Service
@RequiredArgsConstructor
public class UserService {

  private final UserRepository userRepository;
  private final UserMapper userMapper;
  private final AvatarStorageService avatarStorageService;
  private final EmailService emailService;
  private final PasswordEncoder passwordEncoder;
  private final UserSessionRepository userSessionRepository;

  @Value("#{'${app.i18n.supported-locales:fr,en}'.split(',')}")
  private List<String> supportedLocales;

  @Transactional
  public void updatePreferredLocale(User currentUser, UpdateLocaleRequest request) {
    String locale = request.locale().toLowerCase();
    if (!supportedLocales.contains(locale)) {
      throw new UnsupportedLocaleException(locale, supportedLocales);
    }

    currentUser.setPreferredLocale(locale);
    userRepository.save(currentUser);
  }

  @Transactional(readOnly = true)
  public UserProfileResponse getProfile(User currentUser) {
    return userMapper.toProfileResponse(currentUser);
  }

  @Transactional
  public UserProfileResponse updateProfile(User currentUser, UpdateProfileRequest request) {
    String previousEmail = currentUser.getEmail();
    boolean emailChanged = request.email() != null && !request.email().equals(previousEmail);
    if (emailChanged) {
      if (currentUser.getPasswordHash() == null) {
        throw new EmailChangeRequiresPasswordException();
      }
      verifyCurrentPassword(currentUser, request.currentPassword());
      if (userRepository.existsByEmail(request.email())) {
        throw new EmailAlreadyExistsException(request.email());
      }
      currentUser.setEmail(request.email());
    }
    if (request.firstName() != null) {
      currentUser.setFirstName(request.firstName());
    }
    if (request.lastName() != null) {
      currentUser.setLastName(request.lastName());
    }

    userRepository.save(currentUser);

    if (emailChanged) {
      // Alerte envoyée à l'ancienne adresse, après validation : le titulaire est prévenu si ce
      // changement ne vient pas de lui.
      String newEmail = currentUser.getEmail();
      runAfterCommit(
          () -> emailService.sendEmailChangedEmail(currentUser, previousEmail, newEmail));
    }
    return userMapper.toProfileResponse(currentUser);
  }

  @Transactional
  public UserProfileResponse updateSettings(User currentUser, UpdateSettingsRequest request) {
    if (request.theme() != null) {
      currentUser.setTheme(request.theme());
    }
    if (request.expirationAlertDays() != null) {
      currentUser.setExpirationAlertDays(request.expirationAlertDays());
    }
    userRepository.save(currentUser);
    return userMapper.toProfileResponse(currentUser);
  }

  @Transactional
  public void deleteAccount(User currentUser, String currentPassword) {
    // Compte Google sans mot de passe : pas de vérification possible, le jeton d'accès suffit.
    if (currentUser.getPasswordHash() != null) {
      verifyCurrentPassword(currentUser, currentPassword);
    }
    if (currentUser.getAvatarUrl() != null) {
      avatarStorageService.deleteAvatar(currentUser.getAvatarUrl());
    }
    userRepository.delete(currentUser);

    // L'email ne part qu'une fois la suppression validée en base, jamais en cas de rollback.
    runAfterCommit(() -> emailService.sendAccountDeletedEmail(currentUser));
  }

  /**
   * Remplace le mot de passe après vérification de l'actuel. Les autres appareils sont déconnectés
   * (leurs sessions, et donc leurs jetons d'accès, sont révoquées) ; celui qui fait la demande
   * reste connecté. Un email d'alerte est envoyé au titulaire.
   *
   * @param currentSessionId session du jeton d'accès utilisé pour la demande, conservée
   */
  @Transactional
  public void changePassword(
      User currentUser, String currentPassword, String newPassword, UUID currentSessionId) {
    if (currentUser.getPasswordHash() == null) {
      throw new NoPasswordSetException();
    }
    verifyCurrentPassword(currentUser, currentPassword);

    currentUser.setPasswordHash(passwordEncoder.encode(newPassword));
    userRepository.save(currentUser);
    if (currentSessionId == null) {
      userSessionRepository.deleteByUser(currentUser);
    } else {
      userSessionRepository.deleteByUserAndIdNot(currentUser, currentSessionId);
    }

    runAfterCommit(() -> emailService.sendPasswordChangedEmail(currentUser));
  }

  private void verifyCurrentPassword(User currentUser, String currentPassword) {
    if (currentPassword == null
        || currentPassword.isEmpty()
        || !passwordEncoder.matches(currentPassword, currentUser.getPasswordHash())) {
      throw new InvalidCurrentPasswordException();
    }
  }

  private static void runAfterCommit(Runnable action) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            action.run();
          }
        });
  }

  @Transactional
  public AvatarResponse uploadAvatar(User currentUser, MultipartFile fichier) {
    String avatarUrl = avatarStorageService.saveAvatar(currentUser.getId(), fichier);
    currentUser.setAvatarUrl(avatarUrl);
    userRepository.save(currentUser);
    return new AvatarResponse(avatarUrl);
  }

  @Transactional
  public void deleteAvatar(User currentUser) {
    avatarStorageService.deleteAvatar(currentUser.getAvatarUrl());
    currentUser.setAvatarUrl(null);
    userRepository.save(currentUser);
  }
}
