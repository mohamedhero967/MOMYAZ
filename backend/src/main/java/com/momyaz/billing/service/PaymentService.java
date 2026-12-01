package com.momyaz.billing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.billing.domain.Payment;
import com.momyaz.billing.domain.PaymentStatus;
import com.momyaz.billing.domain.PaymentWebhookEvent;
import com.momyaz.billing.provider.PaymentGatewayProvider;
import com.momyaz.billing.repository.PaymentRepository;
import com.momyaz.billing.repository.PaymentWebhookEventRepository;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.course.domain.Course;
import com.momyaz.course.repository.EnrollmentRepository;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.course.service.CourseService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepo;
    private final PaymentWebhookEventRepository webhookRepo;
    private final UserRepository userRepo;
    private final EnrollmentRepository enrollmentRepo;
    private final CourseAccessService accessService;
    private final CourseService courseService;
    private final PaymentGatewayProvider gateway;
    private final AuditLogService auditLogService;
    private final MomyazProperties properties;
    private final ObjectMapper objectMapper;

    public PaymentService(
            PaymentRepository paymentRepo,
            PaymentWebhookEventRepository webhookRepo,
            UserRepository userRepo,
            EnrollmentRepository enrollmentRepo,
            CourseAccessService accessService,
            CourseService courseService,
            PaymentGatewayProvider gateway,
            AuditLogService auditLogService,
            MomyazProperties properties,
            ObjectMapper objectMapper) {
        this.paymentRepo = paymentRepo;
        this.webhookRepo = webhookRepo;
        this.userRepo = userRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.accessService = accessService;
        this.courseService = courseService;
        this.gateway = gateway;
        this.auditLogService = auditLogService;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaymentResponse createCheckout(UUID courseId, String idempotencyKey, UserPrincipal actor) {
        ensurePaymentsEnabled();
        if (actor.getRole() != Role.STUDENT) {
            throw ApiException.forbidden("Only students can initiate course purchase checkout");
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = paymentRepo.findByIdempotencyKey(idempotencyKey.trim());
            if (existing.isPresent()) {
                Payment p = existing.get();
                if (!p.getUser().getId().equals(actor.getId())) {
                    throw ApiException.conflict("Idempotency key belongs to another user");
                }
                return PaymentResponse.from(p);
            }
        }

        Course course = accessService.getCourseOrThrow(courseId);
        if (!course.isVisibleToStudents()) {
            throw ApiException.forbidden("Course is not published or has been archived");
        }
        if (!course.isPaid()) {
            throw ApiException.badRequest("Course is free. Use POST /api/v1/me/courses/{courseId}/enrollment instead.");
        }
        if (enrollmentRepo.existsByCourseIdAndStudentId(courseId, actor.getId())) {
            throw ApiException.conflict("You are already enrolled in this course");
        }

        User student = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        Payment payment = new Payment();
        payment.setUser(student);
        payment.setCourse(course);
        payment.setProvider(gateway.getProviderName());
        payment.setIdempotencyKey(idempotencyKey != null && !idempotencyKey.isBlank() ? idempotencyKey.trim() : null);
        // Server-authoritative price and currency (never accepted from frontend).
        payment.setAmount(course.getPriceAmount());
        payment.setCurrency(course.getCurrency());
        payment.setStatus(PaymentStatus.PENDING);
        payment = paymentRepo.saveAndFlush(payment);

        PaymentGatewayProvider.CheckoutSession session = gateway.createCourseCheckout(
                payment.getId(), student.getId(), course.getId(), payment.getAmount(), payment.getCurrency());
        payment.setProviderPaymentId(session.providerReferenceId());
        payment.setCheckoutUrl(session.checkoutUrl());
        payment = paymentRepo.save(payment);

        return PaymentResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(UUID paymentId, UserPrincipal actor) {
        Payment payment = paymentRepo.findById(paymentId)
                .orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (actor.getRole() != Role.ADMIN && !payment.getUser().getId().equals(actor.getId())) {
            throw ApiException.forbidden("You cannot view another user's payment");
        }
        return PaymentResponse.from(payment);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> listMyPayments(UserPrincipal actor, Pageable pageable) {
        return PageResponse.from(paymentRepo.findByUserId(actor.getId(), pageable).map(PaymentResponse::from));
    }

    /**
     * Processes signed provider payment webhooks idempotently.
     * Grants enrollment ONLY after verifying signature, expected amount, and expected currency.
     */
    @Transactional
    public WebhookAck processPaymentWebhook(String provider, String signatureHeader, String rawBody) {
        ensurePaymentsEnabled();
        if (!gateway.verifyWebhookSignature(signatureHeader, rawBody)) {
            throw ApiException.unauthorized("Invalid payment webhook signature");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            throw ApiException.badRequest("Invalid payment webhook JSON");
        }
        String eventId = root.path("eventId").asText(null);
        String eventType = root.path("eventType").asText(null);
        String providerPaymentId = root.path("providerPaymentId").asText(null);
        if (eventId == null || eventId.isBlank() || eventType == null || providerPaymentId == null) {
            throw ApiException.badRequest("Webhook missing required fields (eventId, eventType, providerPaymentId)");
        }
        if (webhookRepo.existsByEventId(eventId)) {
            return new WebhookAck(true, true, "Duplicate webhook event ignored");
        }

        Payment payment = paymentRepo.findByProviderPaymentId(providerPaymentId)
                .orElseThrow(() -> ApiException.notFound("Unknown providerPaymentId: " + providerPaymentId));

        switch (eventType.toUpperCase()) {
            case "PAYMENT_SUCCEEDED" -> {
                // Out-of-order guard: never reopen a refunded payment.
                if (payment.getStatus() == PaymentStatus.REFUNDED) {
                    recordWebhook(provider, eventId, eventType, rawBody);
                    return new WebhookAck(true, false, "Ignored late SUCCEEDED event on already-refunded payment");
                }
                BigDecimal webhookAmount = root.hasNonNull("amount") ? root.get("amount").decimalValue() : null;
                String webhookCurrency = root.path("currency").asText(null);
                if (webhookAmount == null || webhookAmount.compareTo(payment.getAmount()) != 0
                        || webhookCurrency == null || !webhookCurrency.equalsIgnoreCase(payment.getCurrency())) {
                    throw ApiException.badRequest("Webhook amount or currency does not match expected payment");
                }
                payment.setStatus(PaymentStatus.SUCCEEDED);
                if (payment.getPaidAt() == null) {
                    payment.setPaidAt(Instant.now());
                }
                payment.setFailureReason(null);
                paymentRepo.save(payment);
                // Transactionally create enrollment (idempotent).
                courseService.createOrGetVerifiedPaidEnrollment(payment.getCourse(), payment.getUser(), payment.getId());
            }
            case "PAYMENT_FAILED" -> {
                if (payment.getStatus() == PaymentStatus.PENDING) {
                    payment.setStatus(PaymentStatus.FAILED);
                    payment.setFailureReason(root.path("failureReason").asText("Payment declined by provider"));
                    paymentRepo.save(payment);
                }
            }
            case "PAYMENT_CANCELLED" -> {
                if (payment.getStatus() == PaymentStatus.PENDING) {
                    payment.setStatus(PaymentStatus.CANCELLED);
                    paymentRepo.save(payment);
                }
            }
            case "PAYMENT_REFUNDED" -> {
                applyRefundState(payment, root.path("reason").asText("Refunded via provider webhook"), null);
            }
            default -> {
                recordWebhook(provider, eventId, eventType, rawBody);
                return new WebhookAck(true, false, "Ignored unsupported eventType: " + eventType);
            }
        }

        recordWebhook(provider, eventId, eventType, rawBody);
        return new WebhookAck(true, false, "Processed " + eventType);
    }

    @Transactional
    public PaymentResponse adminRefundPayment(UUID paymentId, String reason, UserPrincipal admin) {
        ensurePaymentsEnabled();
        Payment payment = paymentRepo.findById(paymentId)
                .orElseThrow(() -> ApiException.notFound("Payment not found"));
        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            return PaymentResponse.from(payment);
        }
        if (payment.getStatus() != PaymentStatus.SUCCEEDED) {
            throw ApiException.conflict("Only SUCCEEDED payments can be refunded");
        }
        gateway.refundPayment(payment.getProviderPaymentId(), payment.getAmount(), reason);
        applyRefundState(payment, reason, admin);
        return PaymentResponse.from(payment);
    }

    private void applyRefundState(Payment payment, String reason, UserPrincipal actor) {
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundedAt(Instant.now());
        payment.setRefundReason(reason);
        paymentRepo.save(payment);

        boolean revokedEnrollment = false;
        if (properties.getPayments().isRevokeAccessOnRefund()) {
            var enrollment = enrollmentRepo.findByCourseIdAndStudentId(
                    payment.getCourse().getId(), payment.getUser().getId());
            if (enrollment.isPresent() && payment.getId().equals(enrollment.get().getPaymentId())) {
                enrollmentRepo.delete(enrollment.get());
                revokedEnrollment = true;
            }
        }
        auditLogService.record(actor, "REFUND_PAYMENT", "PAYMENT", payment.getId(), Map.of(
                "amount", payment.getAmount().toString(),
                "currency", payment.getCurrency(),
                "revokedEnrollment", revokedEnrollment,
                "reason", reason != null ? reason : ""
        ));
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

    private void ensurePaymentsEnabled() {
        if (!properties.getPayments().isEnabled()) {
            throw ApiException.serviceUnavailable("PAYMENTS_DISABLED", "Paid checkout features are disabled by configuration");
        }
    }

    public record CheckoutRequest(UUID courseId, String idempotencyKey) {}
    public record RefundRequest(String reason) {}
    public record WebhookAck(boolean accepted, boolean duplicate, String detail) {}

    public record PaymentResponse(
            UUID id,
            UUID userId,
            UUID courseId,
            String courseCode,
            String courseTitle,
            String provider,
            String providerPaymentId,
            BigDecimal amount,
            String currency,
            PaymentStatus status,
            String checkoutUrl,
            String failureReason,
            Instant paidAt,
            Instant refundedAt,
            String refundReason,
            Instant createdAt
    ) {
        public static PaymentResponse from(Payment p) {
            return new PaymentResponse(
                    p.getId(), p.getUser().getId(),
                    p.getCourse().getId(), p.getCourse().getCode(), p.getCourse().getTitle(),
                    p.getProvider(), p.getProviderPaymentId(), p.getAmount(), p.getCurrency(),
                    p.getStatus(), p.getCheckoutUrl(), p.getFailureReason(),
                    p.getPaidAt(), p.getRefundedAt(), p.getRefundReason(), p.getCreatedAt()
            );
        }
    }
}
