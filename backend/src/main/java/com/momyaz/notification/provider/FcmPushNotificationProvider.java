package com.momyaz.notification.provider;

import com.momyaz.common.config.MomyazProperties;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Firebase Cloud Messaging (FCM HTTP v1) push notification adapter for Flutter/mobile clients.
 * Enable by setting PUSH_PROVIDER=fcm, FCM_PROJECT_ID, and FCM_SERVER_KEY (OAuth2 bearer token).
 */
@Component
@ConditionalOnProperty(name = "momyaz.push.provider", havingValue = "fcm")
public class FcmPushNotificationProvider implements PushNotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(FcmPushNotificationProvider.class);

    private final MomyazProperties properties;
    private final RestClient restClient;

    public FcmPushNotificationProvider(MomyazProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public void sendPush(String deviceToken, String title, String body, Map<String, String> data) {
        if (deviceToken == null || deviceToken.isBlank()) {
            return;
        }
        String projectId = properties.getPush().getFcm().getProjectId();
        String serverKey = properties.getPush().getFcm().getServerKey();
        if (projectId == null || projectId.isBlank() || serverKey == null || serverKey.isBlank()) {
            log.warn("FCM push provider is enabled but FCM_PROJECT_ID or FCM_SERVER_KEY is missing");
            return;
        }
        try {
            String url = "https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send";
            Map<String, Object> payload = Map.of(
                    "message", Map.of(
                            "token", deviceToken,
                            "notification", Map.of("title", title, "body", body),
                            "data", data != null ? data : Map.of()
                    )
            );
            restClient.post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serverKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("FCM push delivery failed (in-app notification still saved): {}", ex.getMessage());
        }
    }
}
