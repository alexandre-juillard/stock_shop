package fr.stockshop.stock_api.mail;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import fr.stockshop.stock_api.user.entity.User;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Envoie les emails transactionnels de l'application (confirmation de compte, réinitialisation de
 * mot de passe, confirmation de suppression de compte) au format HTML, via SMTP, traduits selon la
 * langue préférée du destinataire.
 */
@Service
public class EmailService {

  private static final Logger log = LoggerFactory.getLogger(EmailService.class);

  private static final String FIRST_NAME_VARIABLE = "firstName";

  private final JavaMailSender mailSender;
  private final TemplateEngine templateEngine;
  private final MessageSource messageSource;

  @Value("${app.mail.from}")
  private String mailFrom;

  @Value("${app.public-base-url}")
  private String publicBaseUrl;

  @Value("${app.mail.confirmation-path:/account/confirm}")
  private String confirmationPath;

  @Value("${app.mail.reset-password-path:/account/reset-password}")
  private String resetPasswordPath;

  @Value("${app.mail.token-expiration:24h}")
  private Duration tokenExpiration;

  @Value("${app.mail.reset-token-expiration:1h}")
  private Duration resetTokenExpiration;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "mailSender, templateEngine et messageSource sont des beans Spring singletons partagés"
              + " et immuables du point de vue de ce service ; aucune copie défensive n'est"
              + " pertinente ici.")
  public EmailService(
      JavaMailSender mailSender, TemplateEngine templateEngine, MessageSource messageSource) {
    this.mailSender = mailSender;
    this.templateEngine = templateEngine;
    this.messageSource = messageSource;
  }

  /** Envoie l'email de confirmation de compte contenant le lien expirable. */
  @Async
  public void sendAccountConfirmationEmail(User user, String rawToken) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());
    context.setVariable(
        "confirmationLink", publicBaseUrl + confirmationPath + "?token=" + rawToken);
    context.setVariable("expirationHours", tokenExpiration.toHours());

    String subject = messageSource.getMessage("email.confirmation.subject", null, locale);
    send(user.getEmail(), subject, "email/account-confirmation", context);
  }

  /** Envoie l'email de réinitialisation de mot de passe contenant le lien expirable. */
  @Async
  public void sendPasswordResetEmail(User user, String rawToken) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());
    // Jeton dans le fragment (#) : le navigateur ne l'envoie jamais au serveur, il n'apparaît donc
    // dans aucun log d'accès (voir AccountPageController).
    context.setVariable("resetLink", publicBaseUrl + resetPasswordPath + "#token=" + rawToken);
    context.setVariable("expirationHours", resetTokenExpiration.toHours());

    String subject = messageSource.getMessage("email.resetPassword.subject", null, locale);
    send(user.getEmail(), subject, "email/reset-password", context);
  }

  /**
   * Confirme au titulaire que son compte et toutes ses données ont été supprimés. Appelé après la
   * suppression : l'entité n'existe plus en base, seules ses valeurs en mémoire sont utilisées.
   */
  @Async
  public void sendAccountDeletedEmail(User user) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());

    String subject = messageSource.getMessage("email.accountDeleted.subject", null, locale);
    send(user.getEmail(), subject, "email/account-deleted", context);
  }

  /**
   * Prévient le titulaire d'une adresse qu'une inscription a été tentée avec elle alors qu'un
   * compte existe déjà. L'API répond à cette inscription exactement comme à une nouvelle, pour ne
   * pas révéler l'existence du compte : seul le propriétaire de la boîte mail l'apprend.
   */
  @Async
  public void sendAccountAlreadyExistsEmail(User user) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());

    String subject = messageSource.getMessage("email.accountAlreadyExists.subject", null, locale);
    send(user.getEmail(), subject, "email/account-already-exists", context);
  }

  /**
   * Prévient l'ancienne adresse qu'elle n'est plus celle du compte. Si le changement ne vient pas
   * du titulaire, il le sait immédiatement.
   */
  @Async
  public void sendEmailChangedEmail(User user, String previousEmail, String newEmail) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());
    context.setVariable("newEmail", newEmail);

    String subject = messageSource.getMessage("email.emailChanged.subject", null, locale);
    send(previousEmail, subject, "email/email-changed", context);
  }

  /**
   * Alerte le titulaire que son mot de passe vient d'être changé (depuis l'application ou par le
   * lien « mot de passe oublié ») : si ce n'est pas lui, il le sait immédiatement.
   */
  @Async
  public void sendPasswordChangedEmail(User user) {
    Locale locale = resolveLocale(user);
    Context context = new Context(locale);
    context.setVariable(FIRST_NAME_VARIABLE, user.getFirstName());

    String subject = messageSource.getMessage("email.passwordChanged.subject", null, locale);
    send(user.getEmail(), subject, "email/password-changed", context);
  }

  /**
   * Langue du destinataire, telle qu'enregistrée sur son compte (voir {@code
   * User.preferredLocale}).
   */
  private Locale resolveLocale(User user) {
    String code = user.getPreferredLocale();
    return (code == null || code.isBlank()) ? Locale.FRENCH : Locale.forLanguageTag(code);
  }

  private void send(String to, String subject, String templateName, Context context) {
    try {
      MimeMessage message = mailSender.createMimeMessage();
      MimeMessageHelper helper =
          new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(mailFrom);
      helper.setTo(to);
      helper.setSubject(subject);
      helper.setText(templateEngine.process(templateName, context), true);

      mailSender.send(message);
    } catch (MessagingException | MailException ex) {
      // AC-3 : un échec d'envoi ne doit jamais faire échouer la requête HTTP appelante.
      // L'adresse est masquée : une donnée personnelle n'a rien à faire dans les logs.
      log.error("Échec de l'envoi de l'email '{}' à {}", templateName, maskEmail(to), ex);
    }
  }

  /** {@code alice@exemple.fr} devient {@code a***@exemple.fr}. */
  static String maskEmail(String email) {
    if (email == null) {
      return null;
    }
    int at = email.indexOf('@');
    if (at <= 0) {
      return "***";
    }
    return email.charAt(0) + "***" + email.substring(at);
  }
}
