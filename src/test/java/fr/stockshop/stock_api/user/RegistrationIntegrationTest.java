package fr.stockshop.stock_api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.security.TokenService;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.repository.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Vérifie le flux d'inscription publique (POST /api/auth/register).
 *
 * <p>L'envoi effectif de l'email (connexion SMTP réelle) est hors périmètre de ce test : il est
 * déjà couvert indépendamment par {@code EmailServiceTest} (contenu, destinataire, lien). Ici,
 * {@link EmailService} est simulé ({@code @MockitoBean}) afin de vérifier uniquement l'état en base
 * et l'interaction (utilisateur/jeton transmis au service), sans dépendre d'un serveur SMTP réel ni
 * de la disponibilité réseau locale.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RegistrationIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private TokenService tokenService;
  @MockitoBean private EmailService emailService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void registeringWithValidDataCreatesInactiveAccountAndSendsConfirmationEmail() throws Exception {
    String email = "register-" + UUID.randomUUID() + "@test.fr";

    String responseBody =
        mockMvc
            .perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(registerPayload(email, "Password123!", "Alice", "Dupont")))
            .andExpect(status().isAccepted())
            .andExpect(content().string(""))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(responseBody).doesNotContain("Password123!");

    User user = userRepository.findByEmail(email).orElseThrow();
    assertThat(user.isActive()).isFalse();
    assertThat(user.getPasswordHash()).isNotEqualTo("Password123!").startsWith("$2");
    assertThat(passwordEncoder.matches("Password123!", user.getPasswordHash())).isTrue();
    assertThat(user.getConfirmationTokenHash()).isNotBlank();
    assertThat(user.getConfirmationTokenExpiresAt())
        .isAfter(Instant.now())
        .isBefore(Instant.now().plus(25, ChronoUnit.HOURS));

    // EmailService est simulé : on vérifie que l'envoi a bien été déclenché avec le bon
    // utilisateur et un jeton dont le hash correspond à celui persisté en base.
    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
    verify(emailService).sendAccountConfirmationEmail(userCaptor.capture(), tokenCaptor.capture());
    assertThat(userCaptor.getValue().getEmail()).isEqualTo(email);

    String rawTokenFromEmail = tokenCaptor.getValue();
    assertThat(tokenService.hashToken(rawTokenFromEmail))
        .isEqualTo(user.getConfirmationTokenHash());
    assertThat(rawTokenFromEmail).isNotEqualTo(user.getConfirmationTokenHash());
  }

  @Test
  void registeringWithExistingEmailRespondsLikeANewAccountAndWarnsTheOwnerByEmail()
      throws Exception {
    String email = "duplicate-" + UUID.randomUUID() + "@test.fr";

    String firstResponse =
        mockMvc
            .perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(registerPayload(email, "Password123!", "Alice", "Dupont")))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();

    // Même réponse (statut et corps) pour une adresse déjà prise : rien ne permet de savoir
    // qu'un compte existe.
    String secondResponse =
        mockMvc
            .perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(registerPayload(email, "AutreMotDePasse1!", "Eve", "Intruse")))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(secondResponse).isEqualTo(firstResponse);

    long matchingAccounts =
        userRepository.findAll().stream().filter(u -> email.equals(u.getEmail())).count();
    assertThat(matchingAccounts).isEqualTo(1);

    // Le compte d'origine est intact et son titulaire est prévenu par email.
    User user = userRepository.findByEmail(email).orElseThrow();
    assertThat(passwordEncoder.matches("Password123!", user.getPasswordHash())).isTrue();
    assertThat(user.getFirstName()).isEqualTo("Alice");
    ArgumentCaptor<User> warnedUser = ArgumentCaptor.forClass(User.class);
    verify(emailService).sendAccountAlreadyExistsEmail(warnedUser.capture());
    assertThat(warnedUser.getValue().getEmail()).isEqualTo(email);
  }

  @Test
  void registeringNewAccountDoesNotSendAccountAlreadyExistsEmail() throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    registerPayload(
                        "nouveau-" + UUID.randomUUID() + "@test.fr", "Password123!", "A", "B")))
        .andExpect(status().isAccepted());

    verify(emailService, never()).sendAccountAlreadyExistsEmail(any());
  }

  @Test
  void registeringWithShortPasswordReturnsBadRequestOnPasswordField() throws Exception {
    String email = "short-pwd-" + UUID.randomUUID() + "@test.fr";

    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerPayload(email, "short", "Alice", "Dupont")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.password").exists());

    assertThat(userRepository.findByEmail(email)).isEmpty();
  }

  @Test
  void registeringWithTooLongNamesOrPasswordReturnsBadRequestInsteadOfServerError()
      throws Exception {
    String email = "long-fields-" + UUID.randomUUID() + "@test.fr";

    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerPayload(email, "é".repeat(37), "A".repeat(101), "B".repeat(101))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.firstName").exists())
        .andExpect(jsonPath("$.fieldErrors.lastName").exists())
        .andExpect(jsonPath("$.fieldErrors.password").exists());

    assertThat(userRepository.findByEmail(email)).isEmpty();
  }

  @Test
  void registeringWithMissingFieldsReturnsBadRequestListingAllInvalidFields() throws Exception {
    String payload = objectMapper.writeValueAsString(Map.of("email", ""));

    mockMvc
        .perform(
            post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(payload))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.email").exists())
        .andExpect(jsonPath("$.fieldErrors.password").exists())
        .andExpect(jsonPath("$.fieldErrors.firstName").exists())
        .andExpect(jsonPath("$.fieldErrors.lastName").exists());
  }

  @Test
  void emailIsStoredLowercaseAndSameAddressWithOtherCaseDoesNotCreateSecondAccount()
      throws Exception {
    String email = "casse-" + UUID.randomUUID() + "@test.fr";

    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    registerPayload("  " + email.toUpperCase() + " ", "Password123!", "A", "B")))
        .andExpect(status().isAccepted());

    assertThat(userRepository.findByEmail(email)).isPresent();

    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerPayload(email, "Password123!", "A", "B")))
        .andExpect(status().isAccepted());

    assertThat(userRepository.findAll().stream().filter(u -> email.equals(u.getEmail())).count())
        .isEqualTo(1);
    verify(emailService).sendAccountAlreadyExistsEmail(any());
  }

  private String registerPayload(String email, String password, String firstName, String lastName)
      throws Exception {
    return objectMapper.writeValueAsString(
        Map.of(
            "email", email,
            "password", password,
            "firstName", firstName,
            "lastName", lastName));
  }
}
