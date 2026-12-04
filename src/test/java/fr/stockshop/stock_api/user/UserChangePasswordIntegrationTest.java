package fr.stockshop.stock_api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.security.jwt.JwtService;
import fr.stockshop.stock_api.user.entity.Role;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.entity.UserSession;
import fr.stockshop.stock_api.user.repository.UserRepository;
import fr.stockshop.stock_api.user.repository.UserSessionRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * Changement de mot de passe depuis l'application, et rattachement des jetons d'accès à leur
 * session : une session révoquée rend immédiatement son jeton d'accès inutilisable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class UserChangePasswordIntegrationTest {

  private static final String PASSWORD = "Password123!";
  private static final String NEW_PASSWORD = "NouveauMotDePasse456!";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserSessionRepository userSessionRepository;
  @Autowired private JwtService jwtService;
  @Autowired private PasswordEncoder passwordEncoder;
  @MockitoBean private EmailService emailService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void changingPasswordReplacesItAndSendsAlertEmail() throws Exception {
    String email = "chpwd-ok-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    String accessToken = login(email, PASSWORD).get("accessToken").asText();

    mockMvc
        .perform(changePassword(accessToken, PASSWORD, NEW_PASSWORD))
        .andExpect(status().isNoContent());

    mockMvc.perform(loginRequest(email, PASSWORD)).andExpect(status().isUnauthorized());
    mockMvc.perform(loginRequest(email, NEW_PASSWORD)).andExpect(status().isOk());
    verify(emailService).sendPasswordChangedEmail(argThat(user -> email.equals(user.getEmail())));
  }

  @Test
  void changingPasswordKeepsCurrentDeviceAndSignsOutOthers() throws Exception {
    String email = "chpwd-sessions-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    JsonNode thisDevice = login(email, PASSWORD);
    JsonNode otherDevice = login(email, PASSWORD);
    String thisToken = thisDevice.get("accessToken").asText();
    String otherToken = otherDevice.get("accessToken").asText();

    mockMvc
        .perform(changePassword(thisToken, PASSWORD, NEW_PASSWORD))
        .andExpect(status().isNoContent());

    // L'appareil qui a fait la demande reste connecté...
    mockMvc.perform(profile(thisToken)).andExpect(status().isOk());
    mockMvc.perform(refresh(thisDevice.get("refreshToken").asText())).andExpect(status().isOk());
    // ...l'autre est déconnecté immédiatement, jeton d'accès compris.
    mockMvc.perform(profile(otherToken)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(refresh(otherDevice.get("refreshToken").asText()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void wrongCurrentPasswordIsRejected() throws Exception {
    String email = "chpwd-bad-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    String accessToken = login(email, PASSWORD).get("accessToken").asText();

    mockMvc
        .perform(changePassword(accessToken, "MauvaisMotDePasse", NEW_PASSWORD))
        .andExpect(status().isBadRequest());

    mockMvc.perform(loginRequest(email, PASSWORD)).andExpect(status().isOk());
    verify(emailService, never()).sendPasswordChangedEmail(any());
  }

  @Test
  void passwordLongerThanBcryptLimitIsRejected() throws Exception {
    String email = "chpwd-long-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    String accessToken = login(email, PASSWORD).get("accessToken").asText();
    // 37 caractères, mais 74 octets en UTF-8 : au-delà des 72 octets pris en compte par BCrypt.
    String tooLong = "é".repeat(37);

    mockMvc
        .perform(changePassword(accessToken, PASSWORD, tooLong))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(changePassword(accessToken, PASSWORD, "a".repeat(72)))
        .andExpect(status().isNoContent());
  }

  @Test
  void googleAccountWithoutPasswordCannotSetOneWithAccessTokenOnly() throws Exception {
    User user =
        userRepository.save(
            User.builder()
                .email("chpwd-google-" + UUID.randomUUID() + "@test.fr")
                .firstName("Google")
                .lastName("User")
                .role(Role.USER)
                .active(true)
                .build());
    String accessToken = accessTokenWithSession(user);

    mockMvc
        .perform(changePassword(accessToken, "peu importe", NEW_PASSWORD))
        .andExpect(status().isBadRequest());

    assertThat(userRepository.findById(user.getId()).orElseThrow().getPasswordHash()).isNull();
  }

  @Test
  void accessTokenIsRejectedRightAfterLogout() throws Exception {
    String email = "logout-access-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    JsonNode tokens = login(email, PASSWORD);
    String accessToken = tokens.get("accessToken").asText();
    mockMvc.perform(profile(accessToken)).andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("refreshToken", tokens.get("refreshToken").asText()))))
        .andExpect(status().isNoContent());

    mockMvc.perform(profile(accessToken)).andExpect(status().isUnauthorized());
  }

  @Test
  void accessTokenStaysValidAcrossRefreshTokenRotation() throws Exception {
    String email = "rotation-access-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    JsonNode tokens = login(email, PASSWORD);

    String refreshed =
        mockMvc
            .perform(refresh(tokens.get("refreshToken").asText()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    // Même session : le jeton d'accès émis avant la rotation reste valide jusqu'à son expiration.
    mockMvc.perform(profile(tokens.get("accessToken").asText())).andExpect(status().isOk());
    mockMvc
        .perform(profile(objectMapper.readTree(refreshed).get("accessToken").asText()))
        .andExpect(status().isOk());
  }

  @Test
  void accessTokenOfExpiredSessionIsRejected() throws Exception {
    String email = "expired-session-" + UUID.randomUUID() + "@test.fr";
    registerAndActivate(email);
    User user = userRepository.findByEmail(email).orElseThrow();
    UserSession session =
        userSessionRepository.save(
            UserSession.builder()
                .user(user)
                .tokenHash(UUID.randomUUID().toString())
                .expiresAt(Instant.now().minusSeconds(1))
                .build());

    mockMvc
        .perform(profile(jwtService.generateAccessToken(user, session.getId())))
        .andExpect(status().isUnauthorized());
  }

  private String accessTokenWithSession(User user) {
    UserSession session =
        userSessionRepository.save(
            UserSession.builder()
                .user(user)
                .tokenHash(UUID.randomUUID().toString())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
    return jwtService.generateAccessToken(user, session.getId());
  }

  private RequestBuilder changePassword(String accessToken, String current, String next)
      throws Exception {
    return put("/api/users/me/password")
        .header("Authorization", "Bearer " + accessToken)
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            objectMapper.writeValueAsString(
                Map.of("currentPassword", current, "newPassword", next)));
  }

  private RequestBuilder profile(String accessToken) {
    return get("/api/users/me").header("Authorization", "Bearer " + accessToken);
  }

  private RequestBuilder refresh(String refreshToken) throws Exception {
    return post("/api/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken)));
  }

  private RequestBuilder loginRequest(String email, String password) throws Exception {
    return post("/api/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password)));
  }

  private JsonNode login(String email, String password) throws Exception {
    String body =
        mockMvc
            .perform(loginRequest(email, password))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body);
  }

  private void registerAndActivate(String email) throws Exception {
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
                            PASSWORD,
                            "firstName",
                            "Alice",
                            "lastName",
                            "Dupont"))))
        .andExpect(status().isAccepted());
    User user = userRepository.findByEmail(email).orElseThrow();
    user.setActive(true);
    userRepository.save(user);
    assertThat(passwordEncoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
  }
}
