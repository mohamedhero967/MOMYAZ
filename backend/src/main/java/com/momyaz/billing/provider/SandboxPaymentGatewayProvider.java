package com.momyaz.billing.provider;

import com.momyaz.common.config.MomyazProperties;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Deterministic sandbox payment gateway adapter for local development and automated tests.
 * Uses HMAC-SHA256 webhook verification (header: X-Payment-Signature).
 * Never performs live charging; replace with Stripe/Paymob adapter in production.
 */
@Component
public class SandboxPaymentGatewayProvider implements PaymentGatewayProvider {

    private static final Logger log = LoggerFactory.getLogger(SandboxPaymentGatewayProvider.class);

    private final MomyazProperties properties;

    public SandboxPaymentGatewayProvider(MomyazProperties properties) {
        this.properties = properties;
    }

    @Override
    public String getProviderName() {
        return properties.getPayments().getProvider();
    }

    @Override
    public CheckoutSession createCourseCheckout(UUID paymentId, UUID userId, UUID courseId, BigDecimal amount, String currency) {
        String ref = "sbx_pay_" + paymentId.toString().replace("-", "").substring(0, 16);
        String url = properties.getEmail().getFrontendBaseUrl() + "/sandbox-checkout/payment/" + ref;
        return new CheckoutSession(ref, url);
    }

    @Override
    public CheckoutSession createSubscriptionCheckout(UUID subscriptionId, UUID userId, String planCode, BigDecimal amount, String currency) {
        String ref = "sbx_sub_" + subscriptionId.toString().replace("-", "").substring(0, 16);
        String url = properties.getEmail().getFrontendBaseUrl() + "/sandbox-checkout/subscription/" + ref;
        return new CheckoutSession(ref, url);
    }

    @Override
    public void refundPayment(String providerPaymentId, BigDecimal amount, String reason) {
        log.info("[SandboxPayment] Refunded providerPaymentId={} amount={} reason='{}'", providerPaymentId, amount, reason);
    }

    @Override
    public void cancelSubscription(String providerSubscriptionId) {
        log.info("[SandboxPayment] Cancelled providerSubscriptionId={}", providerSubscriptionId);
    }

    @Override
    public boolean verifyWebhookSignature(String signatureHeader, String rawBody) {
        if (signatureHeader == null || signatureHeader.isBlank() || rawBody == null) {
            return false;
        }
        String expected = signWebhookForTesting(rawBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String signWebhookForTesting(String rawBody) {
        try {
            String secret = properties.getPayments().getWebhookSecret();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", ex);
        }
    }
}
