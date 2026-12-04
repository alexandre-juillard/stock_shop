package fr.stockshop.stock_api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.repository.UserRepository;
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

/** Pages HTML ouvertes depuis les liens des emails (activation, nouveau mot de passe). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AccountPageIntegrationTest {

  private static final String MOT_DE_PASSE = "Password123!";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @MockitoBean private EmailService emailService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void confirmPageActivatesAccountWithValidToken() throws Exception {
    String email = "page-confirm-" + UUID.randomUUID() + "@test.fr";
    String rawToken = registerAndCaptureConfirmationToken(email);

    mockMvc
        .perform(get("/account/confirm").param("token", rawToken).header("Accept-Language", "fr"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Compte activ")));

    User user = userRepository.findByEmail(email).orElseThrow();
    assertThat(user.isActive()).isTrue();
    assertThat(user.getConfirmationTokenHash()).isNull();
  }

  @Test
  void confirmPageShowsErrorWithUnknownToken() throws Exception {
    mockMvc
        .perform(get("/account/confirm").param("token", "inconnu").header("Accept-Language", "en"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Activation failed")));
  }

  @Test
  void resetPasswordPageShowsFormWithoutAuthentication() throws Exception {
    mockMvc
        .perform(get("/account/reset-password").param("token", "abc"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("name=\"newPassword\"")))
        .andExpect(content().string(containsString("value=\"abc\"")));
  }

  @Test
  void resetPasswordPageReadsTokenFromFragmentAndSendsNoReferrer() throws Exception {
    // Lien de l'email : /account/reset-password#token=... (le fragment n'arrive pas au serveur).
    mockMvc
        .perform(get("/account/reset-password"))
        .andExpect(status().isOk())
        .andExpect(header().string("Referrer-Policy", "no-referrer"))
        .andExpect(content().string(containsString("window.location.hash")))
        .andExpect(content().string(containsString("id=\"token\"")));
  }

  @Test
  void resetPasswordFormRejectsPasswordLongerThanBcryptLimit() throws Exception {
    mockMvc
        .perform(
            post("/account/reset-password")
                .param("token", "peu-importe")
                .param("newPassword", "é".repeat(37))
                .param("passwordConfirmation", "é".repeat(37)))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("72")));
  }

  @Test
  void resetPasswordFormRejectsMismatchedConfirmation() throws Exception {
    mockMvc
        .perform(
            post("/account/reset-password")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .header("Accept-Language", "fr")
                .param("token", "abc")
                .param("newPassword", "NouveauMotDePasse1!")
                .param("passwordConfirmation", "Different1!"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("ne correspondent pas")));
  }

  @Test
  void resetPasswordFormChangesPasswordWithValidToken() throws Exception {
    String email = "page-reset-" + UUID.randomUUID() + "@test.fr";
    registerAndCaptureConfirmationToken(email);
    User user = userRepository.findByEmail(email).orElseThrow();
    user.setActive(true);
    userRepository.save(user);

    mockMvc
        .perform(
            post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email))))
        .andExpect(status().isOk());
    ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
    verify(emailService).sendPasswordResetEmail(any(), tokenCaptor.capture());

    mockMvc
        .perform(
            post("/account/reset-password")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .header("Accept-Language", "fr")
                .param("token", tokenCaptor.getValue())
                .param("newPassword", "NouveauMotDePasse1!")
                .param("passwordConfirmation", "NouveauMotDePasse1!"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Mot de passe modifi")));

    User updated = userRepository.findByEmail(email).orElseThrow();
    assertThat(passwordEncoder.matches("NouveauMotDePasse1!", updated.getPasswordHash())).isTrue();
  }

  private String registerAndCaptureConfirmationToken(String email) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of(
                            "email",
                            email,
                            "password",
                            MOT_DE_PASSE,
                            "firstName",
                            "Alice",
                            "lastName",
                            "Dupont"))))
        .andExpect(status().isAccepted());

    ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
    verify(emailService).sendAccountConfirmationEmail(any(), tokenCaptor.capture());
    return tokenCaptor.getValue();
  }
}
