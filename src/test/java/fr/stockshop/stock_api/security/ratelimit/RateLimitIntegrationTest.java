package fr.stockshop.stock_api.security.ratelimit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.user.entity.Role;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.repository.UserRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Limiteur réactivé (désactivé par défaut dans le profil de test). */
@SpringBootTest(properties = "app.security.rate-limit.enabled=true")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RateLimitIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @MockitoBean private EmailService emailService;

  @Test
  void loginIsBlockedPerIpAfterTenAttempts() throws Exception {
    String ip = "10.0.0." + (int) (Math.random() * 200 + 1);
    for (int i = 0; i < 10; i++) {
      mockMvc
          .perform(login("inconnu-" + i + "@test.fr", "MauvaisMotDePasse", ip))
          .andExpect(status().isUnauthorized());
    }

    mockMvc
        .perform(login("inconnu-x@test.fr", "MauvaisMotDePasse", ip))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.status").value(429));
  }

  @Test
  void loginIsBlockedPerAccountEvenFromDifferentIps() throws Exception {
    String email = "ratelimit-account-" + UUID.randomUUID() + "@test.fr";
    saveActiveUser(email);
    for (int i = 0; i < 10; i++) {
      mockMvc
          .perform(login(email, "MauvaisMotDePasse", "172.16.1." + (i + 1)))
          .andExpect(status().isUnauthorized());
    }

    // Même le bon mot de passe est refusé tant que la fenêtre n'est pas écoulée.
    mockMvc
        .perform(login(email, "Password123!", "172.16.2.1"))
        .andExpect(status().isTooManyRequests());
  }

  @Test
  void forgotPasswordSendsAtMostThreeEmailsPerAddressWithoutRevealingIt() throws Exception {
    String email = "ratelimit-forgot-" + UUID.randomUUID() + "@test.fr";
    saveActiveUser(email);
    for (int i = 0; i < 5; i++) {
      mockMvc
          .perform(
              post("/api/auth/forgot-password")
                  .with(remoteAddr("192.168.50." + (i + 1)))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"email\":\"" + email + "\"}"))
          .andExpect(status().isOk());
    }

    verify(emailService, times(3)).sendPasswordResetEmail(any(User.class), anyString());
  }

  private void saveActiveUser(String email) {
    userRepository.save(
        User.builder()
            .email(email)
            .passwordHash(passwordEncoder.encode("Password123!"))
            .firstName("Alice")
            .lastName("Dupont")
            .role(Role.USER)
            .active(true)
            .build());
  }

  private static MockHttpServletRequestBuilder login(String email, String password, String ip) {
    return post("/api/auth/login")
        .with(remoteAddr(ip))
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
  }

  private static org.springframework.test.web.servlet.request.RequestPostProcessor remoteAddr(
      String ip) {
    return request -> {
      request.setRemoteAddr(ip);
      return request;
    };
  }
}
