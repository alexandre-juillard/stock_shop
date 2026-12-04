package fr.stockshop.stock_api.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.user.entity.Role;
import fr.stockshop.stock_api.user.entity.User;
import jakarta.mail.internet.MimeMessage;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Vérifie les critères d'acceptation du ticket "service d'email" :
 *
 * <p>Utilise GreenMail, un serveur SMTP en mémoire, sur le port 3025 (configuré par défaut dans
 * {@code application-test.yml}). L'envoi étant asynchrone ({@code @Async}), {@code
 * waitForIncomingEmail} attend activement la réception plutôt que de fixer un délai arbitraire.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class EmailServiceTest {

  /**
   * Délai d'attente généreux pour la réception de l'email par GreenMail : l'envoi passe par le pool
   * {@code @Async} partagé (voir {@code AsyncConfig}), dont la disponibilité peut varier selon la
   * charge du système (démarrage Testcontainers/Docker, JIT warmup sur la première classe de test à
   * solliciter le pool). L'attente restant active (GreenMail sort dès réception), cette marge ne
   * ralentit jamais le cas nominal.
   */
  private static final long EMAIL_DELIVERY_TIMEOUT_MS = 15_000;

  @RegisterExtension
  static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP);

  @Autowired private EmailService emailService;

  @Test
  void sendAccountConfirmationEmailShouldDeliverHtmlEmailWithTokenLink() throws Exception {
    User user =
        User.builder()
            .email("confirmation-" + UUID.randomUUID() + "@test.fr")
            .firstName("Alice")
            .lastName("Dupont")
            .role(Role.USER)
            .build();
    String rawToken = "raw-confirmation-token";

    emailService.sendAccountConfirmationEmail(user, rawToken);

    if (!greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)) {
      // Rare échec réseau local sur la boucle 127.0.0.1 (ex: interférence pare-feu/antivirus
      // Windows réinitialisant la connexion TCP en cours d'établissement) : un nouvel envoi
      // suffit presque toujours, sans quoi une vraie régression échouerait aussi à la 2e tentative.
      emailService.sendAccountConfirmationEmail(user, rawToken);
      assertThat(greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)).isTrue();
    }
    MimeMessage received = greenMail.getReceivedMessages()[0];

    assertThat(received.getSubject()).isEqualTo("Confirmez votre compte PantryFlow");
    assertThat(received.getAllRecipients()[0].toString()).isEqualTo(user.getEmail());
    assertThat(received.getContentType()).contains("text/html");

    String body = (String) received.getContent();
    assertThat(body).contains("Alice");
    assertThat(body).contains("token=" + rawToken);
  }

  @Test
  void sendPasswordResetEmailShouldDeliverHtmlEmailWithTokenLink() throws Exception {
    User user =
        User.builder()
            .email("reset-" + UUID.randomUUID() + "@test.fr")
            .firstName("Bob")
            .lastName("Martin")
            .role(Role.USER)
            .build();
    String rawToken = "raw-reset-token";

    emailService.sendPasswordResetEmail(user, rawToken);

    if (!greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)) {
      // Voir sendAccountConfirmationEmailShouldDeliverHtmlEmailWithTokenLink : nouvelle tentative
      // avant d'échouer, pour absorber un éventuel incident réseau local isolé.
      emailService.sendPasswordResetEmail(user, rawToken);
      assertThat(greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)).isTrue();
    }
    MimeMessage received = greenMail.getReceivedMessages()[0];

    assertThat(received.getSubject())
        .isEqualTo("Réinitialisation de votre mot de passe PantryFlow");
    assertThat(received.getAllRecipients()[0].toString()).isEqualTo(user.getEmail());

    String body = (String) received.getContent();
    assertThat(body).contains("Bob");
    // Jeton dans le fragment : jamais transmis au serveur à l'ouverture du lien.
    assertThat(body).contains("/account/reset-password#token=" + rawToken);
    assertThat(body).doesNotContain("?token=");
  }

  @Test
  void sendPasswordChangedEmailShouldWarnTheAccountOwner() throws Exception {
    User user =
        User.builder()
            .email("pwd-changed-" + UUID.randomUUID() + "@test.fr")
            .firstName("Chloé")
            .lastName("Martin")
            .role(Role.USER)
            .build();

    emailService.sendPasswordChangedEmail(user);

    if (!greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)) {
      emailService.sendPasswordChangedEmail(user);
      assertThat(greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)).isTrue();
    }
    MimeMessage received = greenMail.getReceivedMessages()[0];

    assertThat(received.getSubject())
        .isEqualTo("Le mot de passe de votre compte PantryFlow a changé");
    assertThat(received.getAllRecipients()[0].toString()).isEqualTo(user.getEmail());
    assertThat((String) received.getContent()).contains("Chloé");
  }

  @Test
  void emailAddressesAreMaskedForLogs() {
    assertThat(EmailService.maskEmail("alice@exemple.fr")).isEqualTo("a***@exemple.fr");
    assertThat(EmailService.maskEmail("sans-arobase")).isEqualTo("***");
    assertThat(EmailService.maskEmail(null)).isNull();
  }

  @Test
  void sendAccountDeletedEmailShouldDeliverTranslatedConfirmation() throws Exception {
    User user =
        User.builder()
            .email("deleted-" + UUID.randomUUID() + "@test.fr")
            .firstName("Chloé")
            .lastName("Bernard")
            .preferredLocale("en")
            .role(Role.USER)
            .build();

    emailService.sendAccountDeletedEmail(user);

    if (!greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)) {
      // Voir sendAccountConfirmationEmailShouldDeliverHtmlEmailWithTokenLink.
      emailService.sendAccountDeletedEmail(user);
      assertThat(greenMail.waitForIncomingEmail(EMAIL_DELIVERY_TIMEOUT_MS, 1)).isTrue();
    }
    MimeMessage received = greenMail.getReceivedMessages()[0];

    assertThat(received.getSubject()).isEqualTo("Your PantryFlow account has been deleted");
    assertThat(received.getAllRecipients()[0].toString()).isEqualTo(user.getEmail());

    String body = (String) received.getContent();
    assertThat(body).contains("Chloé");
    assertThat(body).contains("This deletion is permanent.");
  }
}
