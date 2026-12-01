package com.momyaz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.auth.service.DevEmailProvider;
import com.momyaz.billing.provider.PaymentGatewayProvider;
import com.momyaz.live.provider.LiveKitProvider;
import com.momyaz.quiz.repository.QuizAttemptRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class AuditCompletionIntegrationTest extends AbstractIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PaymentGatewayProvider paymentGateway;
    @Autowired private LiveKitProvider liveKitProvider;
    @Autowired private DevEmailProvider devEmailProvider;
    @Autowired private QuizAttemptRepository quizAttemptRepo;

    @Test
    void quizRejectsDuplicateQuestionIdsInvalidOptionIndexAndEnforcesTimeLimit() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");
        String cs401Id = findCourseIdByCode(student1Token, "CS401");
        String materialId = getJson("/api/v1/courses/" + cs401Id + "/materials", student1Token, 200)
                .path("items").get(0).path("id").asText();

        JsonNode draft = postJson("/api/v1/courses/" + cs401Id + "/quizzes/generate", instructorToken, Map.of(
                "title", "Audit Guard Quiz",
                "materialIds", List.of(materialId),
                "mcqCount", 1,
                "shortAnswerCount", 0,
                "timeLimitMinutes", 10
        ), 201);
        String quizId = draft.path("id").asText();
        String mcqId = draft.path("questions").get(0).path("id").asText();
        int correctIdx = draft.path("questions").get(0).path("correctOptionIndex").asInt();
        postJson("/api/v1/quizzes/" + quizId + "/publish", instructorToken, Map.of(), 200);

        JsonNode attempt = postJson("/api/v1/quizzes/" + quizId + "/attempts", student1Token, Map.of(), 201);
        String attemptId = attempt.path("id").asText();
        assertThat(attempt.path("expiresAt").asText()).isNotBlank();

        // Duplicate questionId rejected (400)
        postJson("/api/v1/quiz-attempts/" + attemptId + "/submit", student1Token, Map.of(
                "answers", List.of(
                        Map.of("questionId", mcqId, "selectedOptionIndex", correctIdx),
                        Map.of("questionId", mcqId, "selectedOptionIndex", correctIdx)
                )
        ), 400);

        // Out-of-bounds MCQ option index rejected (400)
        postJson("/api/v1/quiz-attempts/" + attemptId + "/submit", student1Token, Map.of(
                "answers", List.of(Map.of("questionId", mcqId, "selectedOptionIndex", 99))
        ), 400);

        // Simulate expired attempt deadline -> rejected with QUIZ_TIME_LIMIT_EXCEEDED
        var entity = quizAttemptRepo.findById(UUID.fromString(attemptId)).orElseThrow();
        entity.setStartedAt(Instant.now().minus(15, ChronoUnit.MINUTES));
        quizAttemptRepo.saveAndFlush(entity);

        JsonNode expired = postJson("/api/v1/quiz-attempts/" + attemptId + "/submit", student1Token, Map.of(
                "answers", List.of(Map.of("questionId", mcqId, "selectedOptionIndex", correctIdx))
        ), 400);
        assertThat(expired.path("code").asText()).isEqualTo("QUIZ_TIME_LIMIT_EXCEEDED");
    }

    @Test
    void lateAssignmentPenaltyAppliedOnGradingAndStrictDeadlineEnforced() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");
        String cs401Id = findCourseIdByCode(student1Token, "CS401");

        // Assignment with past deadline, late allowed, 20% penalty
        JsonNode lateAllowed = postJson("/api/v1/courses/" + cs401Id + "/assignments", instructorToken, Map.of(
                "title", "Past Due With Penalty",
                "dueAt", Instant.now().minus(2, ChronoUnit.HOURS).toString(),
                "maxScore", 100.0,
                "published", true,
                "allowLateSubmissions", true,
                "latePenaltyPercent", 20
        ), 201);
        String lateAssignmentId = lateAllowed.path("id").asText();

        MockMultipartFile file = new MockMultipartFile("file", "late.txt", "text/plain", "late work".getBytes(StandardCharsets.UTF_8));
        MvcResult subRes = mockMvc.perform(multipart("/api/v1/assignments/" + lateAssignmentId + "/submissions")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.late").value(true))
                .andReturn();
        String subId = objectMapper.readTree(subRes.getResponse().getContentAsString()).path("id").asText();

        // Instructor grades raw 90 -> final score must be 72.00 (20% penalty applied once)
        JsonNode graded = putJson("/api/v1/submissions/" + subId + "/grade", instructorToken, Map.of(
                "score", 90.0,
                "feedback", "Good work, submitted late"
        ), 200);
        assertThat(graded.path("rawScore").asDouble()).isEqualTo(90.0);
        assertThat(graded.path("latePenaltyAppliedPercent").asInt()).isEqualTo(20);
        assertThat(graded.path("score").asDouble()).isEqualTo(72.0);

        // Assignment with past deadline and allowLateSubmissions=false -> rejected (400)
        JsonNode strict = postJson("/api/v1/courses/" + cs401Id + "/assignments", instructorToken, Map.of(
                "title", "Strict Deadline",
                "dueAt", Instant.now().minus(1, ChronoUnit.HOURS).toString(),
                "maxScore", 100.0,
                "published", true,
                "allowLateSubmissions", false
        ), 201);
        mockMvc.perform(multipart("/api/v1/assignments/" + strict.path("id").asText() + "/submissions")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void accountDeactivationPasswordChangeSessionRevocationAndPaginationValidation() throws Exception {
        String adminToken = login("admin@momyaz.local", "Admin123!");
        String email = "revoke.user." + UUID.randomUUID().toString().substring(0, 8) + "@momyaz.edu";
        JsonNode reg = postJson("/api/v1/auth/register", null, Map.of(
                "email", email, "password", "Password123!", "fullName", "Revoke Test"
        ), 201);
        String userId = reg.path("user").path("id").asText();
        String access = reg.path("accessToken").asText();
        String refresh = reg.path("refreshToken").asText();

        // Pagination validation: negative page & zero size return 400
        mockMvc.perform(get("/api/v1/courses?page=-1&size=10").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/courses?page=0&size=0").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isBadRequest());

        // Deactivate user -> existing JWT and refresh token are immediately rejected
        patchJson("/api/v1/admin/users/" + userId, adminToken, Map.of("active", false), 200);
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", refresh), 401);

        // Reactivating user does NOT restore previously revoked tokens
        patchJson("/api/v1/admin/users/" + userId, adminToken, Map.of("active", true), 200);
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", refresh), 401);

        // New login works -> password change revokes that new JWT immediately
        String freshAccess = login(email, "Password123!");
        mockMvc.perform(post("/api/v1/me/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + freshAccess)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "currentPassword", "Password123!", "newPassword", "NewStrongPass456!"))))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + freshAccess))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void catalogSelfEnrollmentContentCrudProgressDashboardsReviewsAndCertificates() throws Exception {
        String adminToken = login("admin@momyaz.local", "Admin123!");
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");

        // Public catalog works without authentication
        JsonNode catalog = getJson("/api/v1/catalog/courses?search=Distributed", null, 200);
        assertThat(catalog.path("items").size()).isGreaterThanOrEqualTo(1);

        // Create a dedicated free course with 2 lessons, reorder & delete 1
        String code = "FREE" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        JsonNode course = postJson("/api/v1/courses", instructorToken, Map.of(
                "code", code, "title", "Self Enroll Course", "description", "Public free course", "published", true
        ), 201);
        String courseId = course.path("id").asText();

        JsonNode mod = postJson("/api/v1/courses/" + courseId + "/modules", instructorToken, Map.of("title", "Mod 1"), 201);
        String modId = mod.path("id").asText();
        patchJson("/api/v1/courses/" + courseId + "/modules/" + modId, instructorToken, Map.of("title", "Mod 1 Updated"), 200);

        String l1 = postJson("/api/v1/courses/" + courseId + "/modules/" + modId + "/lessons", instructorToken,
                Map.of("title", "Lesson A"), 201).path("id").asText();
        String l2 = postJson("/api/v1/courses/" + courseId + "/modules/" + modId + "/lessons", instructorToken,
                Map.of("title", "Lesson B"), 201).path("id").asText();
        patchJson("/api/v1/courses/" + courseId + "/modules/" + modId + "/lessons/reorder", instructorToken,
                Map.of("orderedIds", List.of(l2, l1)), 200);
        mockMvc.perform(delete("/api/v1/courses/" + courseId + "/modules/" + modId + "/lessons/" + l2)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + instructorToken))
                .andExpect(status().isNoContent());

        // Student self-enrolls, completes lesson, gets 100% progress, posts review, claims & verifies certificate
        String studentToken = login("student2@momyaz.local", "Student123!");
        postJson("/api/v1/me/courses/" + courseId + "/enrollment", studentToken, Map.of(), 201);
        // Duplicate self-enrollment rejected (409)
        postJson("/api/v1/me/courses/" + courseId + "/enrollment", studentToken, Map.of(), 409);

        postJson("/api/v1/me/courses/" + courseId + "/lessons/" + l1 + "/complete", studentToken, Map.of(), 200);
        JsonNode prog = getJson("/api/v1/me/courses/" + courseId + "/progress", studentToken, 200);
        assertThat(prog.path("completionPercentage").asInt()).isEqualTo(100);

        JsonNode review = postJson("/api/v1/courses/" + courseId + "/reviews", studentToken,
                Map.of("rating", 5, "comment", "Super clear course!"), 201);
        assertThat(review.path("rating").asInt()).isEqualTo(5);

        JsonNode cert = postJson("/api/v1/courses/" + courseId + "/certificates/issue", studentToken, Map.of(), 201);
        String certId = cert.path("id").asText();
        JsonNode verified = getJson("/api/v1/certificates/" + certId + "/verify", null, 200);
        assertThat(verified.path("valid").asBoolean()).isTrue();

        // Dashboards for Student, Instructor, Admin
        getJson("/api/v1/student/dashboard/overview", studentToken, 200);
        getJson("/api/v1/instructor/dashboard/overview", instructorToken, 200);
        getJson("/api/v1/instructor/courses/" + courseId + "/analytics", instructorToken, 200);
        getJson("/api/v1/instructor/courses/" + courseId + "/student-progress", instructorToken, 200);
        getJson("/api/v1/admin/dashboard/overview", adminToken, 200);
        getJson("/api/v1/admin/dashboard/user-statistics", adminToken, 200);
        getJson("/api/v1/admin/dashboard/course-statistics", adminToken, 200);
        getJson("/api/v1/admin/audit-logs", adminToken, 200);

        // Unpublishing hides course from student access (403) while instructor still has access (200)
        patchJson("/api/v1/admin/courses/" + courseId + "/status", adminToken, Map.of("published", false), 200);
        mockMvc.perform(get("/api/v1/courses/" + courseId).header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());
        getJson("/api/v1/courses/" + courseId, instructorToken, 200);
    }

    @Test
    void recordedVideoUploadSignedPlaybackProgressAndEntitlement() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");
        String student2Token = login("student2@momyaz.local", "Student123!");
        String cs401Id = findCourseIdByCode(student1Token, "CS401");

        MockMultipartFile mp4 = new MockMultipartFile("file", "lecture1.mp4", "video/mp4",
                "FAKE_MP4_BINARY_STREAM_DATA".getBytes(StandardCharsets.UTF_8));

        // Student cannot upload video
        mockMvc.perform(multipart("/api/v1/courses/" + cs401Id + "/videos/upload")
                        .file(mp4).header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        // Instructor uploads video
        MvcResult up = mockMvc.perform(multipart("/api/v1/courses/" + cs401Id + "/videos/upload")
                        .file(mp4).param("title", "Raft Recorded Video").param("durationSeconds", "600")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + instructorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andReturn();
        String videoId = objectMapper.readTree(up.getResponse().getContentAsString()).path("id").asText();

        // Unenrolled student2 cannot get playback token (403)
        postJson("/api/v1/videos/" + videoId + "/playback", student2Token, Map.of(), 403);

        // Enrolled student1 gets signed playback URL and streams video (200)
        JsonNode pb = postJson("/api/v1/videos/" + videoId + "/playback", student1Token, Map.of(), 200);
        mockMvc.perform(get(pb.path("playbackUrl").asText()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"));

        // Tampered playback token rejected (401)
        mockMvc.perform(get("/api/v1/videos/stream/" + videoId + "?token=invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        // Student1 saves resume progress
        JsonNode vp = patchJson("/api/v1/me/videos/" + videoId + "/progress", student1Token,
                Map.of("positionSeconds", 120, "watchedDurationSeconds", 120, "completed", false), 200);
        assertThat(vp.path("positionSeconds").asInt()).isEqualTo(120);
    }

    @Test
    void paidCheckoutSignedWebhookIdempotencyRefundAndSubscriptionEntitlement() throws Exception {
        String adminToken = login("admin@momyaz.local", "Admin123!");
        String student1Token = login("student1@momyaz.local", "Student123!");

        // Find seeded paid course CS501 ($49.99)
        JsonNode catalog = getJson("/api/v1/catalog/courses?search=CS501", null, 200);
        String cs501Id = catalog.path("items").get(0).path("id").asText();

        // Free self-enrollment on paid course rejected (403)
        postJson("/api/v1/me/courses/" + cs501Id + "/enrollment", student1Token, Map.of(), 403);

        // Create checkout
        JsonNode checkout = postJson("/api/v1/payments/checkout", student1Token,
                Map.of("courseId", cs501Id, "idempotencyKey", "idem-" + UUID.randomUUID()), 201);
        String paymentId = checkout.path("id").asText();
        String providerRef = checkout.path("providerPaymentId").asText();

        // Unverified webhook rejected (401)
        mockMvc.perform(post("/api/v1/webhooks/payments/sandbox")
                        .header("X-Payment-Signature", "bad-sig")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":\"e1\",\"eventType\":\"PAYMENT_SUCCEEDED\",\"providerPaymentId\":\"" + providerRef + "\"}"))
                .andExpect(status().isUnauthorized());

        // Mismatched amount rejected (400) and does NOT grant access
        String badAmountBody = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-bad-amt-" + UUID.randomUUID(),
                "eventType", "PAYMENT_SUCCEEDED",
                "providerPaymentId", providerRef,
                "amount", 1.00,
                "currency", "USD"
        ));
        mockMvc.perform(post("/api/v1/webhooks/payments/sandbox")
                        .header("X-Payment-Signature", paymentGateway.signWebhookForTesting(badAmountBody))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badAmountBody))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/courses/" + cs501Id).header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        // Valid signed webhook grants enrollment; duplicate delivery is idempotent
        String okEventId = "evt-ok-" + UUID.randomUUID();
        String okBody = objectMapper.writeValueAsString(Map.of(
                "eventId", okEventId,
                "eventType", "PAYMENT_SUCCEEDED",
                "providerPaymentId", providerRef,
                "amount", 49.99,
                "currency", "USD"
        ));
        String okSig = paymentGateway.signWebhookForTesting(okBody);
        mockMvc.perform(post("/api/v1/webhooks/payments/sandbox")
                        .header("X-Payment-Signature", okSig)
                        .contentType(MediaType.APPLICATION_JSON).content(okBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(false));
        mockMvc.perform(post("/api/v1/webhooks/payments/sandbox")
                        .header("X-Payment-Signature", okSig)
                        .contentType(MediaType.APPLICATION_JSON).content(okBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true));

        // Student1 now has access to CS501
        getJson("/api/v1/courses/" + cs501Id, student1Token, 200);

        // Admin refunds payment -> revokes access
        postJson("/api/v1/admin/payments/" + paymentId + "/refund", adminToken, Map.of("reason", "Requested by student"), 200);
        mockMvc.perform(get("/api/v1/courses/" + cs501Id).header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());

        // Subscription lifecycle grants access to CS501, immediate cancel revokes access
        JsonNode plans = getJson("/api/v1/subscriptions/plans", null, 200);
        String planId = plans.get(0).path("id").asText();
        JsonNode subCheckout = postJson("/api/v1/subscriptions/checkout", student1Token, Map.of("planId", planId), 201);
        String subRef = subCheckout.path("subscription").path("providerSubscriptionId").asText();

        String subActBody = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-sub-act-" + UUID.randomUUID(),
                "eventType", "SUBSCRIPTION_ACTIVATED",
                "providerSubscriptionId", subRef,
                "paymentReference", "inv-001"
        ));
        mockMvc.perform(post("/api/v1/webhooks/subscriptions/sandbox")
                        .header("X-Payment-Signature", paymentGateway.signWebhookForTesting(subActBody))
                        .contentType(MediaType.APPLICATION_JSON).content(subActBody))
                .andExpect(status().isOk());

        getJson("/api/v1/courses/" + cs501Id, student1Token, 200);

        postJson("/api/v1/subscriptions/cancel", student1Token, Map.of("immediate", true), 200);
        mockMvc.perform(get("/api/v1/courses/" + cs501Id).header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());
    }

    @Test
    void passwordResetEmailVerificationDevicesAndLiveKitEgressWebhook() throws Exception {
        String email = "lifecycle." + UUID.randomUUID().toString().substring(0, 8) + "@momyaz.edu";
        JsonNode reg = postJson("/api/v1/auth/register", null, Map.of(
                "email", email, "password", "InitialPass123!", "fullName", "Lifecycle Student"
        ), 201);
        String token = reg.path("accessToken").asText();

        // Email verification
        postJson("/api/v1/auth/resend-verification", null, Map.of("email", email), 200);
        String verifyTok = devEmailProvider.getLastVerificationTokenForTesting(email);
        assertThat(verifyTok).isNotBlank();
        postJson("/api/v1/auth/verify-email", null, Map.of("token", verifyTok), 200);
        assertThat(getJson("/api/v1/me", token, 200).path("emailVerified").asBoolean()).isTrue();

        // Password reset
        postJson("/api/v1/auth/forgot-password", null, Map.of("email", email), 200);
        String resetTok = devEmailProvider.getLastResetTokenForTesting(email);
        assertThat(resetTok).isNotBlank();
        postJson("/api/v1/auth/reset-password", null, Map.of("token", resetTok, "newPassword", "ResetPass789!"), 200);
        String newToken = login(email, "ResetPass789!");

        // Devices & notification preferences
        JsonNode device = postJson("/api/v1/me/devices", newToken,
                Map.of("deviceToken", "fcm-tok-" + UUID.randomUUID(), "platform", "ANDROID", "deviceName", "Pixel 9"), 201);
        patchJson("/api/v1/me/notification-preferences", newToken, Map.of("pushEnabled", false), 200);
        mockMvc.perform(delete("/api/v1/me/devices/" + device.path("id").asText())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken))
                .andExpect(status().isNoContent());

        // LiveKit egress_ended webhook updates recording outputUrl idempotently
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String cs401Id = findCourseIdByCode(instructorToken, "CS401");
        String sessionId = postJson("/api/v1/courses/" + cs401Id + "/live-sessions", instructorToken, Map.of(
                "title", "Egress Test Session",
                "scheduledStartAt", Instant.now().plus(1, ChronoUnit.HOURS).toString(),
                "scheduledEndAt", Instant.now().plus(2, ChronoUnit.HOURS).toString()
        ), 201).path("id").asText();

        JsonNode rec = postJson("/api/v1/live-sessions/" + sessionId + "/recordings/start", instructorToken, Map.of(), 201);
        String recId = rec.path("id").asText();
        String egressId = rec.path("providerEgressId").asText();

        String egressBody = objectMapper.writeValueAsString(Map.of(
                "id", "ev-egress-" + UUID.randomUUID(),
                "event", "egress_ended",
                "egressInfo", Map.of(
                        "egressId", egressId,
                        "status", "EGRESS_COMPLETE",
                        "fileResults", List.of(Map.of("location", "s3://momyaz-recordings/session-1.mp4"))
                )
        ));
        mockMvc.perform(post("/api/v1/webhooks/livekit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + liveKitProvider.signWebhookForTesting(egressBody))
                        .contentType(MediaType.APPLICATION_JSON).content(egressBody))
                .andExpect(status().isOk());

        JsonNode updatedRec = getJson("/api/v1/recordings/" + recId, instructorToken, 200);
        assertThat(updatedRec.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(updatedRec.path("outputUrl").asText()).isEqualTo("s3://momyaz-recordings/session-1.mp4");
    }

    private String login(String email, String password) throws Exception {
        return postJson("/api/v1/auth/login", null, Map.of("email", email, "password", password), 200)
                .path("accessToken").asText();
    }

    private String findCourseIdByCode(String token, String code) throws Exception {
        JsonNode list = getJson("/api/v1/courses", token, 200);
        for (JsonNode item : list.path("items")) {
            if (code.equals(item.path("code").asText())) {
                return item.path("id").asText();
            }
        }
        throw new AssertionError("Course not found: " + code);
    }

    private JsonNode getJson(String path, String bearerToken, int expectedStatus) throws Exception {
        var req = get(path);
        if (bearerToken != null) req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode postJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        var req = post(path).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode putJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        var req = put(path).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode patchJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        var req = patch(path).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }
}
