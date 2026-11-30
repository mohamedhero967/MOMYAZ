package com.momyaz.notification.provider;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "momyaz.push.provider", havingValue = "noop", matchIfMissing = true)
public class NoOpPushNotificationProvider implements PushNotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(NoOpPushNotificationProvider.class);

    @Override
    public void sendPush(String deviceToken, String title, String body, Map<String, String> data) {
        if (deviceToken != null && !deviceToken.isBlank()) {
            log.debug("[NoOpPush] Would send push to token={} title='{}'", deviceToken, title);
        }
    }
}
