package com.momyaz.auth.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Development email provider that logs outbound password-reset and email-verification links
 * and keeps the latest token in memory for automated integration test assertions.
 * Replace with an SMTP / SendGrid / SES implementation in production.
 */
@Component
public class DevEmailProvider {

    private static final Logger log = LoggerFactory.getLogger(DevEmailProvider.class);

    private final Map<String, String> lastResetTokensByEmail = new ConcurrentHashMap<>();
    private final Map<String, String> lastVerifyTokensByEmail = new ConcurrentHashMap<>();

    public void sendPasswordResetEmail(String toEmail, String rawToken, String resetLink) {
        lastResetTokensByEmail.put(toEmail.toLowerCase(), rawToken);
        log.info("[DevEmail] Password reset for {} -> {}", toEmail, resetLink);
    }

    public void sendVerificationEmail(String toEmail, String rawToken, String verifyLink) {
        lastVerifyTokensByEmail.put(toEmail.toLowerCase(), rawToken);
        log.info("[DevEmail] Email verification for {} -> {}", toEmail, verifyLink);
    }

    public String getLastResetTokenForTesting(String email) {
        return lastResetTokensByEmail.get(email.toLowerCase());
    }

    public String getLastVerificationTokenForTesting(String email) {
        return lastVerifyTokensByEmail.get(email.toLowerCase());
    }
}
