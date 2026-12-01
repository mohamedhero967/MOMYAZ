package com.momyaz.billing.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.billing.service.PaymentService;
import com.momyaz.billing.service.PaymentService.*;
import com.momyaz.billing.service.SubscriptionService;
import com.momyaz.billing.service.SubscriptionService.*;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Payments & Subscriptions", description = "One-time course checkout, signed payment webhooks, refunds, and platform subscription lifecycle")
public class BillingController {

    private final PaymentService paymentService;
    private final SubscriptionService subscriptionService;

    public BillingController(PaymentService paymentService, SubscriptionService subscriptionService) {
        this.paymentService = paymentService;
        this.subscriptionService = subscriptionService;
    }

    // ---- One-Time Course Payments ----

    @PostMapping("/payments/checkout")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Create a course purchase checkout session",
            description = "Server derives course price and currency from database. Enrollment is granted only after verified payment webhook.")
    public ResponseEntity<PaymentResponse> createPaymentCheckout(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody CheckoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.createCheckout(request.courseId(), request.idempotencyKey(), principal));
    }

    @GetMapping("/payments/{paymentId}")
    @Operation(summary = "Get payment status by ID (owner or admin)")
    public ResponseEntity<PaymentResponse> getPayment(
            @PathVariable UUID paymentId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(paymentService.getPayment(paymentId, principal));
    }

    @GetMapping("/me/payments")
    @Operation(summary = "List authenticated user's payment history")
    public ResponseEntity<PageResponse<PaymentResponse>> myPayments(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(paymentService.listMyPayments(
                principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @PostMapping("/webhooks/payments/{provider}")
    @SecurityRequirements
    @Operation(summary = "Receive signed payment provider webhook",
            description = "Authenticated via X-Payment-Signature HMAC-SHA256 header. Verifies event idempotency, amount, and currency before creating enrollment.")
    public ResponseEntity<WebhookAck> paymentWebhook(
            @PathVariable String provider,
            @RequestHeader(value = "X-Payment-Signature", required = false) String signature,
            @RequestBody String rawBody) {
        return ResponseEntity.ok(paymentService.processPaymentWebhook(provider, signature, rawBody));
    }

    @PostMapping("/admin/payments/{paymentId}/refund")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Initiate an authorized payment refund (admin)",
            description = "Marks payment REFUNDED and revokes payment-linked enrollment when revokeAccessOnRefund is enabled.")
    public ResponseEntity<PaymentResponse> refundPayment(
            @PathVariable UUID paymentId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) RefundRequest request) {
        String reason = request != null ? request.reason() : "Admin refund";
        return ResponseEntity.ok(paymentService.adminRefundPayment(paymentId, reason, principal));
    }

    // ---- Platform Subscriptions ----

    @GetMapping("/subscriptions/plans")
    @SecurityRequirements
    @Operation(summary = "List active platform subscription plans")
    public ResponseEntity<List<PlanResponse>> listPlans() {
        return ResponseEntity.ok(subscriptionService.listActivePlans());
    }

    @PostMapping("/subscriptions/checkout")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Create a subscription checkout session")
    public ResponseEntity<SubscriptionCheckoutResponse> createSubscriptionCheckout(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody SubscriptionCheckoutRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(subscriptionService.createCheckout(request.planId(), principal));
    }

    @GetMapping("/me/subscription")
    @Operation(summary = "Get authenticated user's latest subscription")
    public ResponseEntity<SubscriptionResponse> mySubscription(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(subscriptionService.getMyCurrentSubscription(principal));
    }

    @GetMapping("/me/subscription/history")
    @Operation(summary = "List authenticated user's subscription history")
    public ResponseEntity<PageResponse<SubscriptionResponse>> mySubscriptionHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(subscriptionService.getMySubscriptionHistory(
                principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @PostMapping("/subscriptions/cancel")
    @Operation(summary = "Cancel active subscription (immediate or at period end)")
    public ResponseEntity<SubscriptionResponse> cancelSubscription(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) CancelSubscriptionRequest request) {
        boolean immediate = request != null && request.immediate();
        return ResponseEntity.ok(subscriptionService.cancelMySubscription(immediate, principal));
    }

    @PostMapping("/webhooks/subscriptions/{provider}")
    @SecurityRequirements
    @Operation(summary = "Receive signed subscription lifecycle webhook",
            description = "Authenticated via X-Payment-Signature HMAC-SHA256 header.")
    public ResponseEntity<WebhookAck> subscriptionWebhook(
            @PathVariable String provider,
            @RequestHeader(value = "X-Payment-Signature", required = false) String signature,
            @RequestBody String rawBody) {
        return ResponseEntity.ok(subscriptionService.processSubscriptionWebhook(provider, signature, rawBody));
    }
}
