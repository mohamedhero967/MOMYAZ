package com.momyaz.billing.provider;

import java.math.BigDecimal;
import java.util.UUID;

public interface PaymentGatewayProvider {

    String getProviderName();

    CheckoutSession createCourseCheckout(UUID paymentId, UUID userId, UUID courseId, BigDecimal amount, String currency);

    CheckoutSession createSubscriptionCheckout(UUID subscriptionId, UUID userId, String planCode, BigDecimal amount, String currency);

    void refundPayment(String providerPaymentId, BigDecimal amount, String reason);

    void cancelSubscription(String providerSubscriptionId);

    boolean verifyWebhookSignature(String signatureHeader, String rawBody);

    String signWebhookForTesting(String rawBody);

    record CheckoutSession(String providerReferenceId, String checkoutUrl) {}
}
