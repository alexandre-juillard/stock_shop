package fr.stockshop.stock_api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.repository.UserRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class UserDeleteAccountIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @MockitoBean private EmailService emailService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void deletingAccountRemovesUserFromDatabaseAndReturns204() throws Exception {
    String email = "delete-account-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc.perform(deleteAccount(accessToken, "Password123!")).andExpect(status().isNoContent());

    assertThat(userRepository.findByEmail(email)).isEmpty();
  }

  @Test
  void deletingAccountSendsConfirmationEmailToAccountAddress() throws Exception {
    String email = "delete-mail-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc.perform(deleteAccount(accessToken, "Password123!")).andExpect(status().isNoContent());

    verify(emailService)
        .sendAccountDeletedEmail(
            argThat(user -> email.equals(user.getEmail()) && "Alice".equals(user.getFirstName())));
  }

  @Test
  void deletedAccountCanNoLongerLogIn() throws Exception {
    String email = "delete-login-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc.perform(deleteAccount(accessToken, "Password123!")).andExpect(status().isNoContent());

    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("email", email, "password", "Password123!"))))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void previousTokenIsInvalidAfterAccountDeletion() throws Exception {
    String email = "delete-token-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc.perform(deleteAccount(accessToken, "Password123!")).andExpect(status().isNoContent());

    mockMvc
        .perform(get("/api/users/me").header("Authorization", "Bearer " + accessToken))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void deletingAccountWithoutPasswordIsRejectedAndKeepsAccount() throws Exception {
    String email = "delete-nopwd-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc
        .perform(delete("/api/users/me").header("Authorization", "Bearer " + accessToken))
        .andExpect(status().isBadRequest());

    assertThat(userRepository.findByEmail(email)).isPresent();
  }

  @Test
  void deletingAccountWithWrongPasswordIsRejectedAndKeepsAccount() throws Exception {
    String email = "delete-badpwd-" + UUID.randomUUID() + "@test.fr";
    String accessToken = registerActivateAndLogin(email);

    mockMvc
        .perform(deleteAccount(accessToken, "MauvaisMotDePasse"))
        .andExpect(status().isBadRequest());

    assertThat(userRepository.findByEmail(email)).isPresent();
  }

  private org.springframework.test.web.servlet.RequestBuilder deleteAccount(
      String accessToken, String password) throws Exception {
    return delete("/api/users/me")
        .header("Authorization", "Bearer " + accessToken)
        .contentType(MediaType.APPLICATION_JSON)
        .content(objectMapper.writeValueAsString(Map.of("currentPassword", password)));
  }

  private String registerActivateAndLogin(String email) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of(
                            "email", email,
                            "password", "Password123!",
                            "firstName", "Alice",
                            "lastName", "Dupont"))))
        .andExpect(status().isAccepted());

    User user = userRepository.findByEmail(email).orElseThrow();
    user.setActive(true);
    userRepository.save(user);

    String body =
        mockMvc
            .perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            Map.of("email", email, "password", "Password123!"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    return objectMapper.readTree(body).get("accessToken").asText();
  }
}
