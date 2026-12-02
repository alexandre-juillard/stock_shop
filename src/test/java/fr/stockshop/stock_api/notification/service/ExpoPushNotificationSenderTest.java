package fr.stockshop.stock_api.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class ExpoPushNotificationSenderTest {

  private static final String URL_EXPO = "https://expo.test/push/send";

  private MockRestServiceServer serveurExpo;
  private ExpoPushNotificationSender sender;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    serveurExpo = MockRestServiceServer.bindTo(builder).build();
    sender = new ExpoPushNotificationSender(builder, URL_EXPO, "jeton-secret");
  }

  @Test
  void sendsMessagesAndReturnsTokensOfUnregisteredDevices() {
    serveurExpo
        .expect(requestTo(URL_EXPO))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer jeton-secret"))
        .andExpect(jsonPath("$[0].to").value("ExponentPushToken[a]"))
        .andExpect(jsonPath("$[0].title").value("Titre"))
        .andExpect(jsonPath("$[1].body").value("Corps"))
        .andRespond(
            withSuccess(
                """
                {"data":[
                  {"status":"ok","id":"1"},
                  {"status":"error","message":"gone","details":{"error":"DeviceNotRegistered"}},
                  {"status":"error","message":"rate","details":{"error":"MessageRateExceeded"}}
                ]}
                """,
                MediaType.APPLICATION_JSON));

    List<String> invalides =
        sender.sendToTokens(
            List.of("ExponentPushToken[a]", "ExponentPushToken[b]", "ExponentPushToken[c]"),
            "Titre",
            "Corps");

    assertThat(invalides).containsExactly("ExponentPushToken[b]");
    serveurExpo.verify();
  }

  @Test
  void splitsTokensIntoBatchesOfOneHundred() {
    serveurExpo
        .expect(times(2), requestTo(URL_EXPO))
        .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

    List<String> tokens =
        IntStream.range(0, ExpoPushNotificationSender.TAILLE_MAXIMALE_LOT + 1)
            .mapToObj(index -> "ExponentPushToken[" + index + "]")
            .toList();

    assertThat(sender.sendToTokens(tokens, "Titre", "Corps")).isEmpty();
    serveurExpo.verify();
  }

  @Test
  void doesNotPropagateServerErrors() {
    serveurExpo.expect(requestTo(URL_EXPO)).andRespond(withServerError());

    assertThat(sender.sendToTokens(List.of("ExponentPushToken[a]"), "Titre", "Corps")).isEmpty();
  }
}
