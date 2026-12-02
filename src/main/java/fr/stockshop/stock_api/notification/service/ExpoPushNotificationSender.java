package fr.stockshop.stock_api.notification.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Envoie les notifications push via le service push d'Expo, qui relaie vers FCM (Android) et APNs
 * (iOS) à partir des tokens {@code ExponentPushToken[...]} fournis par l'application mobile.
 * Documentation : https://docs.expo.dev/push-notifications/sending-notifications/
 */
@Service
@Profile("!test")
@Slf4j
public class ExpoPushNotificationSender implements PushNotificationSender {

  /** Limite du service Expo : 100 messages par requête. */
  static final int TAILLE_MAXIMALE_LOT = 100;

  private static final String ERREUR_APPAREIL_NON_ENREGISTRE = "DeviceNotRegistered";

  private final RestClient restClient;

  @Autowired
  public ExpoPushNotificationSender(
      @Value("${app.push.expo-url:https://exp.host/--/api/v2/push/send}") String urlExpo,
      @Value("${app.push.expo-access-token:}") String jetonAccesExpo) {
    this(RestClient.builder(), urlExpo, jetonAccesExpo);
  }

  ExpoPushNotificationSender(
      RestClient.Builder restClientBuilder, String urlExpo, String jetonAccesExpo) {
    RestClient.Builder builder =
        restClientBuilder
            .baseUrl(urlExpo)
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
    if (!jetonAccesExpo.isBlank()) {
      builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + jetonAccesExpo);
    }
    this.restClient = builder.build();
  }

  @Override
  public List<String> sendToTokens(List<String> tokens, String title, String body) {
    List<String> tokensInvalides = new ArrayList<>();
    for (int debut = 0; debut < tokens.size(); debut += TAILLE_MAXIMALE_LOT) {
      List<String> lot =
          tokens.subList(debut, Math.min(debut + TAILLE_MAXIMALE_LOT, tokens.size()));
      tokensInvalides.addAll(envoyerLot(lot, title, body));
    }
    return tokensInvalides;
  }

  private List<String> envoyerLot(List<String> lot, String titre, String message) {
    List<Map<String, Object>> messages =
        lot.stream()
            .map(
                token ->
                    Map.<String, Object>of(
                        "to", token, "title", titre, "body", message, "sound", "default"))
            .toList();

    try {
      ReponseExpo reponse =
          restClient
              .post()
              .contentType(MediaType.APPLICATION_JSON)
              .body(messages)
              .retrieve()
              .body(ReponseExpo.class);
      return extraireTokensInvalides(lot, reponse);
    } catch (RestClientException ex) {
      // Un échec d'envoi ne doit pas interrompre le job : les autres lots sont tentés.
      log.error("Échec de l'envoi push Expo ({} destinataires)", lot.size(), ex);
      return List.of();
    }
  }

  /** Les tickets sont renvoyés dans le même ordre que les messages envoyés. */
  static List<String> extraireTokensInvalides(List<String> lot, ReponseExpo reponse) {
    if (reponse == null || reponse.data() == null) {
      return List.of();
    }

    List<String> tokensInvalides = new ArrayList<>();
    for (int index = 0; index < Math.min(lot.size(), reponse.data().size()); index++) {
      TicketExpo ticket = reponse.data().get(index);
      if (!"error".equals(ticket.status())) {
        continue;
      }
      if (ticket.details() != null
          && ERREUR_APPAREIL_NON_ENREGISTRE.equals(ticket.details().error())) {
        tokensInvalides.add(lot.get(index));
      } else {
        log.warn("Échec d'envoi push Expo non lié à un token invalide : {}", ticket.message());
      }
    }
    return tokensInvalides;
  }

  record ReponseExpo(List<TicketExpo> data) {}

  record TicketExpo(String status, String message, DetailsTicket details) {}

  record DetailsTicket(String error) {}
}
