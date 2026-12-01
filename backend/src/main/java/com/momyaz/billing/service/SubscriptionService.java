package com.momyaz.billing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.billing.domain.*;
import com.momyaz.billing.provider.PaymentGatewayProvider;
import com.momyaz.billing.repository.PaymentWebhookEventRepository;
import com.momyaz.billing.repository.SubscriptionPlanRepository;
import com.momyaz.billing.repository.SubscriptionRepository;
import com.momyaz.billing.service.PaymentService.WebhookAck;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.course.service.SubscriptionEntitlementPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubscriptionService implements SubscriptionEntitlementPort {

    private final SubscriptionPlanRepository planRepo;
    private final SubscriptionRepository subscriptionRepo;
    private final PaymentWebhookEventRepository webhookRepo;
    private final UserRepository userRepo;
    private final PaymentGatewayProvider gateway;
    private final AuditLogService auditLogService;
    private final MomyazProperties properties;
    private final ObjectMapper objectMapper;

    public SubscriptionService(
            SubscriptionPlanRepository planRepo,
            SubscriptionRepository subscriptionRepo,
            PaymentWebhookEventRepository webhookRepo,
            UserRepository userRepo,
            PaymentGatewayProvider gateway,
            AuditLogService auditLogService,
            MomyazProperties properties,
            ObjectMapper objectMapper) {
        this.planRepo = planRepo;
        this.subscriptionRepo = subscriptionRepo;
        this.webhookRepo = webhookRepo;
        this.userRepo = userRepo;
        this.gateway = gateway;
        this.auditLogService = auditLogService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveSubscription(UUID userId) {
        Instant now = Instant.now();
        return subscriptionRepo.findByUserIdAndStatus(userId, SubscriptionStatus.ACTIVE).stream()
                .anyMatch(s -> s.getCurrentPeriodEnd() == null || s.getCurrentPeriodEnd().isAfter(now));
    }

    @Transactional(readOnly = true)
    public List<PlanResponse> listActivePlans() {
        return planRepo.findByActiveTrueOrderByPriceAmountAsc().stream().map(PlanResponse::from).toList();
    }

    @Transactional
    public SubscriptionCheckoutResponse createCheckout(UUID planId, UserPrincipal actor) {
        if (!properties.getPayments().isEnabled()) {
            throw ApiException.serviceUnavailable("PAYMENTS_DISABLED", "Subscription checkout is disabled by configuration");
        }
        SubscriptionPlan plan = planRepo.findById(planId)
                .filter(SubscriptionPlan::isActive)
                .orElseThrow(() -> ApiException.notFound("Active subscription plan not found"));

        if (hasActiveSubscription(actor.getId())) {
            throw ApiException.conflict("You already have an active subscription");
        }

        User user = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        Subscription sub = new Subscription();
        sub.setUser(user);
        sub.setPlan(plan);
        sub.setProvider(gateway.getProviderName());
        sub.setStatus(SubscriptionStatus.PENDING);
        sub.setBillingInterval(plan.getBillingInterval());
        sub = subscriptionRepo.saveAndFlush(sub);

        PaymentGatewayProvider.CheckoutSession session = gateway.createSubscriptionCheckout(
                sub.getId(), user.getId(), plan.getCode(), plan.getPriceAmount(), plan.getCurrency());
        sub.setProviderSubscriptionId(session.providerReferenceId());
        sub = subscriptionRepo.save(sub);

        return new SubscriptionCheckoutResponse(SubscriptionResponse.from(sub), session.checkoutUrl());
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse getMyCurrentSubscription(UserPrincipal actor) {
        Subscription sub = subscriptionRepo.findFirstByUserIdOrderByCreatedAtDesc(actor.getId())
                .orElseThrow(() -> ApiException.notFound("No subscription found for current user"));
        return SubscriptionResponse.from(sub);
    }

    @Transactional(readOnly = true)
    public PageResponse<SubscriptionResponse> getMySubscriptionHistory(UserPrincipal actor, Pageable pageable) {
        return PageResponse.from(subscriptionRepo.findByUserId(actor.getId(), pageable).map(SubscriptionResponse::from));
    }

    @Transactional
    public SubscriptionResponse cancelMySubscription(boolean immediate, UserPrincipal actor) {
        Subscription sub = subscriptionRepo.findByUserIdAndStatus(actor.getId(), SubscriptionStatus.ACTIVE)
                .stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("No active subscription to cancel"));

        gateway.cancelSubscription(sub.getProviderSubscriptionId());
        sub.setCancelledAt(Instant.now());
        if (immediate) {
            sub.setStatus(SubscriptionStatus.CANCELLED);
            sub.setCancelAtPeriodEnd(false);
        } else {
            sub.setCancelAtPeriodEnd(true);
        }
        sub = subscriptionRepo.save(sub);
        auditLogService.record(actor, "CANCEL_SUBSCRIPTION", "SUBSCRIPTION", sub.getId(),
                Map.of("immediate", immediate, "status", sub.getStatus().name()));
        return SubscriptionResponse.from(sub);
    }

    @Transactional
    public WebhookAck processSubscriptionWebhook(String provider, String signatureHeader, String rawBody) {
        if (!gateway.verifyWebhookSignature(signatureHeader, rawBody)) {
            throw ApiException.unauthorized("Invalid subscription webhook signature");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw ApiException.badRequest("Invalid subscription webhook JSON");
        }
        String eventId = root.path("eventId").asText(null);
        String eventType = root.path("eventType").asText(null);
        String providerSubId = root.path("providerSubscriptionId").asText(null);
        if (eventId == null || eventId.isBlank() || eventType == null || providerSubId == null) {
            throw ApiException.badRequest("Webhook missing eventId, eventType, or providerSubscriptionId");
        }
        if (webhookRepo.existsByEventId(eventId)) {
            return new WebhookAck(true, true, "Duplicate subscription webhook ignored");
        }

        Subscription sub = subscriptionRepo.findByProviderSubscriptionId(providerSubId)
                .orElseThrow(() -> ApiException.notFound("Unknown providerSubscriptionId: " + providerSubId));

        Instant now = Instant.now();
        long periodDays = "YEARLY".equalsIgnoreCase(sub.getBillingInterval()) ? 365 : 30;

        switch (eventType.toUpperCase()) {
            case "SUBSCRIPTION_ACTIVATED", "SUBSCRIPTION_RENEWED" -> {
                sub.setStatus(SubscriptionStatus.ACTIVE);
                sub.setCurrentPeriodStart(now);
                sub.setCurrentPeriodEnd(now.plus(periodDays, ChronoUnit.DAYS));
                sub.setLastPaymentReference(root.path("paymentReference").asText(null));
                sub.setCancelAtPeriodEnd(false);
            }
            case "SUBSCRIPTION_PAST_DUE" -> sub.setStatus(SubscriptionStatus.PAST_DUE);
            case "SUBSCRIPTION_CANCELLED" -> {
                sub.setStatus(SubscriptionStatus.CANCELLED);
                sub.setCancelledAt(now);
            }
            case "SUBSCRIPTION_EXPIRED" -> {
                sub.setStatus(SubscriptionStatus.EXPIRED);
                sub.setCurrentPeriodEnd(now);
            }
            case "SUBSCRIPTION_FAILED" -> sub.setStatus(SubscriptionStatus.FAILED);
            default -> {
                recordWebhook(provider, eventId, eventType, rawBody);
                return new WebhookAck(true, false, "Ignored unsupported subscription event: " + eventType);
            }
        }
        subscriptionRepo.save(sub);
        recordWebhook(provider, eventId, eventType, rawBody);
        return new WebhookAck(true, false, "Processed " + eventType);
    }

    private void recordWebhook(String provider, String eventId, String eventType, String rawBody) {
        PaymentWebhookEvent ev = new PaymentWebhookEvent();
        ev.setProvider(provider);
        ev.setEventId(eventId);
        ev.setEventType(eventType);
        ev.setPayloadJson(rawBody);
        ev.setProcessedAt(Instant.now());
        webhookRepo.save(ev);
    }

    public record PlanResponse(
            UUID id,
            String code,
            String name,
            String description,
            BigDecimal priceAmount,
            String currency,
            String billingInterval
    ) {
        public static PlanResponse from(SubscriptionPlan p) {
            return new PlanResponse(p.getId(), p.getCode(), p.getName(), p.getDescription(),
                    p.getPriceAmount(), p.getCurrency(), p.getBillingInterval());
        }
    }

    public record SubscriptionResponse(
            UUID id,
            UUID planId,
            String planCode,
            String planName,
            String provider,
            String providerSubscriptionId,
            SubscriptionStatus status,
            String billingInterval,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant cancelledAt,
            boolean cancelAtPeriodEnd,
            String lastPaymentReference,
            Instant createdAt
    ) {
        public static SubscriptionResponse from(Subscription s) {
            return new SubscriptionResponse(
                    s.getId(), s.getPlan().getId(), s.getPlan().getCode(), s.getPlan().getName(),
                    s.getProvider(), s.getProviderSubscriptionId(), s.getStatus(), s.getBillingInterval(),
                    s.getCurrentPeriodStart(), s.getCurrentPeriodEnd(), s.getCancelledAt(),
                    s.isCancelAtPeriodEnd(), s.getLastPaymentReference(), s.getCreatedAt()
            );
        }
    }

    public record SubscriptionCheckoutRequest(UUID planId) {}
    public record CancelSubscriptionRequest(boolean immediate) {}
    public record SubscriptionCheckoutResponse(SubscriptionResponse subscription, String checkoutUrl) {}
}
