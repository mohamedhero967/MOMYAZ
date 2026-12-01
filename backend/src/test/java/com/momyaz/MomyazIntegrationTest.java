package com.momyaz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.auth.security.TotpService;
import com.momyaz.live.provider.LiveKitProvider;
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

class MomyazIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TotpService totpService;

    @Autowired
    private LiveKitProvider liveKitProvider;

    @Test
    void healthAndOpenApiAreAvailable() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.info.title").value("MOMYAZ Smart Learning Platform API"));
    }

    @Test
    void authRegistrationRefreshRotationLogoutAndMfaRecoveryFlow() throws Exception {
        String email = "mfa.student." + UUID.randomUUID().toString().substring(0, 8) + "@momyaz.edu";
        JsonNode reg = postJson("/api/v1/auth/register", null, Map.of(
                "email", email,
                "password", "Password123!",
                "fullName", "MFA Test Student"
        ), 201);
        assertThat(reg.path("user").path("role").asText()).isEqualTo("STUDENT");
        String access = reg.path("accessToken").asText();
        String refresh1 = reg.path("refreshToken").asText();

        // /me works
        mockMvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // Rotate refresh token
        JsonNode refreshed = postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", refresh1), 200);
        String refresh2 = refreshed.path("refreshToken").asText();
        assertThat(refresh2).isNotEqualTo(refresh1);

        // Old refresh token is rejected
        postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", refresh1), 401);

        // Enroll TOTP MFA and confirm
        JsonNode enroll = postJson("/api/v1/me/mfa/enroll", access, Map.of(), 200);
        String secret = enroll.path("secret").asText();
        String code = totpService.generateCode(secret, Instant.now());
        JsonNode confirmed = postJson("/api/v1/me/mfa/confirm", access, Map.of("totpCode", code), 200);
        assertThat(confirmed.path("mfaEnabled").asBoolean()).isTrue();
        String recoveryCode = confirmed.path("recoveryCodes").get(0).asText();

        // Login now returns MFA challenge
        JsonNode challenge = postJson("/api/v1/auth/login", null, Map.of(
                "email", email,
                "password", "Password123!"
        ), 200);
        assertThat(challenge.path("mfaRequired").asBoolean()).isTrue();
        String challengeToken = challenge.path("mfaChallengeToken").asText();

        // Complete login with single-use recovery code
        JsonNode mfaVerified = postJson("/api/v1/auth/mfa/verify-login", null, Map.of(
                "mfaChallengeToken", challengeToken,
                "recoveryCode", recoveryCode
        ), 200);
        assertThat(mfaVerified.path("accessToken").asText()).isNotBlank();
        String refreshAfterMfa = mfaVerified.path("refreshToken").asText();

        // Reusing the same recovery code fails
        postJson("/api/v1/auth/mfa/verify-login", null, Map.of(
                "mfaChallengeToken", challengeToken,
                "recoveryCode", recoveryCode
        ), 401);

        // Logout revokes refresh token
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshAfterMfa))))
                .andExpect(status().isNoContent());
        postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", refreshAfterMfa), 401);
    }

    @Test
    void studentFlowAuthorizedDownloadAndCrossCourseAccessDenied() throws Exception {
        String student1Token = login("student1@momyaz.local", "Student123!");
        String student2Token = login("student2@momyaz.local", "Student123!");

        JsonNode s1Courses = getJson("/api/v1/courses", student1Token, 200);
        assertThat(s1Courses.path("items").size()).isEqualTo(1);
        String cs401Id = s1Courses.path("items").get(0).path("id").asText();
        assertThat(s1Courses.path("items").get(0).path("code").asText()).isEqualTo("CS401");

        JsonNode s2Courses = getJson("/api/v1/courses", student2Token, 200);
        String ai302Id = s2Courses.path("items").get(0).path("id").asText();
        assertThat(s2Courses.path("items").get(0).path("code").asText()).isEqualTo("AI302");

        // Student1 lists & downloads authorized CS401 material
        JsonNode materials = getJson("/api/v1/courses/" + cs401Id + "/materials", student1Token, 200);
        assertThat(materials.path("items").size()).isGreaterThanOrEqualTo(1);
        String csMaterialId = materials.path("items").get(0).path("id").asText();

        MvcResult dl = mockMvc.perform(get("/api/v1/courses/" + cs401Id + "/materials/" + csMaterialId + "/download")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andReturn();
        assertThat(dl.getResponse().getContentAsByteArray().length).isGreaterThan(100);

        // Cross-course access is DENIED (403)
        mockMvc.perform(get("/api/v1/courses/" + ai302Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/courses/" + ai302Id + "/materials")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isForbidden());
        postJson("/api/v1/courses/" + ai302Id + "/ai/ask", student1Token,
                Map.of("question", "What is RAG?"), 403);
    }

    @Test
    void assignmentSubmissionRevisionsGradingPrivacyAndNotifications() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");
        String student2Token = login("student2@momyaz.local", "Student123!");

        String cs401Id = findCourseIdByCode(student1Token, "CS401");
        JsonNode assignments = getJson("/api/v1/courses/" + cs401Id + "/assignments", student1Token, 200);
        String assignmentId = null;
        for (JsonNode item : assignments.path("items")) {
            if ("Lab 1: Raft Leader Election Simulator".equals(item.path("title").asText())) {
                assignmentId = item.path("id").asText();
                break;
            }
        }
        assertThat(assignmentId).isNotNull();

        // Student1 submits revision 1 and revision 2
        MockMultipartFile rev1File = new MockMultipartFile("file", "raft-v1.txt", "text/plain",
                "Initial Raft leader election implementation".getBytes(StandardCharsets.UTF_8));
        MvcResult r1 = mockMvc.perform(multipart("/api/v1/assignments/" + assignmentId + "/submissions")
                        .file(rev1File)
                        .param("notes", "First draft")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentRevisionNumber").value(1))
                .andReturn();
        String submissionId = objectMapper.readTree(r1.getResponse().getContentAsString()).path("id").asText();

        MockMultipartFile rev2File = new MockMultipartFile("file", "raft-v2.txt", "text/plain",
                "Improved Raft leader election with heartbeat timeout".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/assignments/" + assignmentId + "/submissions")
                        .file(rev2File)
                        .param("notes", "Added split-vote handling")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currentRevisionNumber").value(2))
                .andExpect(jsonPath("$.revisions.length()").value(2));

        // Student2 CANNOT read Student1's submission
        mockMvc.perform(get("/api/v1/submissions/" + submissionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token))
                .andExpect(status().isForbidden());

        // Instructor grades Student1's submission
        JsonNode graded = putJson("/api/v1/submissions/" + submissionId + "/grade", instructorToken, Map.of(
                "score", 95.0,
                "feedback", "Strong quorum implementation and clear revision notes."
        ), 200);
        assertThat(graded.path("status").asText()).isEqualTo("GRADED");
        assertThat(graded.path("score").asDouble()).isEqualTo(95.0);

        // Student1 views own graded submission and receives notification
        JsonNode mySub = getJson("/api/v1/assignments/" + assignmentId + "/my-submission", student1Token, 200);
        assertThat(mySub.path("feedback").asText()).contains("Strong quorum");

        JsonNode unread = getJson("/api/v1/notifications/unread-count", student1Token, 200);
        assertThat(unread.path("unreadCount").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void courseScopedRagCitationsInsufficientEvidenceHintModeAndQuizWorkflow() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");

        String cs401Id = findCourseIdByCode(student1Token, "CS401");
        JsonNode materials = getJson("/api/v1/courses/" + cs401Id + "/materials", student1Token, 200);
        String materialId = materials.path("items").get(0).path("id").asText();

        // Cited RAG answer
        JsonNode ragAnswer = postJson("/api/v1/courses/" + cs401Id + "/ai/ask", student1Token, Map.of(
                "question", "How does Raft leader election work with heartbeats and majority quorum?"
        ), 200);
        assertThat(ragAnswer.path("sufficientEvidence").asBoolean()).isTrue();
        assertThat(ragAnswer.path("citations").size()).isGreaterThanOrEqualTo(1);
        assertThat(ragAnswer.path("citations").get(0).path("materialId").asText()).isEqualTo(materialId);
        assertThat(ragAnswer.path("citations").get(0).path("filename").asText()).isEqualTo("lecture-01-raft.pdf");
        assertThat(ragAnswer.path("citations").get(0).path("pageOrSlideNumber").asInt()).isGreaterThanOrEqualTo(1);

        // Insufficient evidence for unrelated topic
        JsonNode unrelated = postJson("/api/v1/courses/" + cs401Id + "/ai/ask", student1Token, Map.of(
                "question", "What ingredients were used in medieval Byzantine pastries?"
        ), 200);
        assertThat(unrelated.path("sufficientEvidence").asBoolean()).isFalse();
        assertThat(unrelated.path("citations").size()).isEqualTo(0);

        // Assignment hint mode
        JsonNode assignments = getJson("/api/v1/courses/" + cs401Id + "/assignments", student1Token, 200);
        String assignmentId = assignments.path("items").get(0).path("id").asText();
        JsonNode hint = postJson("/api/v1/courses/" + cs401Id + "/ai/hint", student1Token, Map.of(
                "assignmentId", assignmentId,
                "question", "How should I structure election timeouts?"
        ), 200);
        assertThat(hint.path("answerKeyWithheld").asBoolean()).isTrue();
        assertThat(hint.path("nextSteps").size()).isGreaterThanOrEqualTo(1);

        // Quiz workflow: generate draft -> publish -> student attempt (no keys!) -> submit -> instructor review
        JsonNode draft = postJson("/api/v1/courses/" + cs401Id + "/quizzes/generate", instructorToken, Map.of(
                "title", "Raft Checkpoint Quiz",
                "description", "Covers lecture 1",
                "materialIds", List.of(materialId),
                "mcqCount", 1,
                "shortAnswerCount", 1,
                "timeLimitMinutes", 15
        ), 201);
        String quizId = draft.path("id").asText();
        assertThat(draft.path("status").asText()).isEqualTo("DRAFT");
        assertThat(draft.path("questions").size()).isEqualTo(2);
        // Instructor sees answer keys
        assertThat(draft.path("questions").get(0).path("correctOptionIndex").isInt()).isTrue();
        String mcqId = draft.path("questions").get(0).path("id").asText();
        int correctIdx = draft.path("questions").get(0).path("correctOptionIndex").asInt();
        String shortId = draft.path("questions").get(1).path("id").asText();

        // Publish quiz
        postJson("/api/v1/quizzes/" + quizId + "/publish", instructorToken, Map.of(), 200);

        // Student starts attempt -> answer keys MUST be null
        JsonNode attempt = postJson("/api/v1/quizzes/" + quizId + "/attempts", student1Token, Map.of(), 201);
        String attemptId = attempt.path("id").asText();
        assertThat(attempt.path("questions").get(0).path("correctOptionIndex").isNull()).isTrue();
        assertThat(attempt.path("questions").get(1).path("modelAnswer").isNull()).isTrue();

        // Student submits MCQ (correct) + short answer
        JsonNode submitted = postJson("/api/v1/quiz-attempts/" + attemptId + "/submit", student1Token, Map.of(
                "answers", List.of(
                        Map.of("questionId", mcqId, "selectedOptionIndex", correctIdx),
                        Map.of("questionId", shortId, "shortAnswerText", "Followers become candidates after timeout and seek majority votes.")
                )
        ), 200);
        assertThat(submitted.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.path("autoScore").asDouble()).isEqualTo(1.0);

        // Instructor reviews short answer
        JsonNode reviewed = putJson("/api/v1/quiz-attempts/" + attemptId + "/review", instructorToken, Map.of(
                "reviews", List.of(
                        Map.of("questionId", shortId, "pointsAwarded", 2.0, "instructorFeedback", "Accurate explanation.")
                )
        ), 200);
        assertThat(reviewed.path("status").asText()).isEqualTo("GRADED");
        assertThat(reviewed.path("totalScore").asDouble()).isEqualTo(3.0);
    }

    @Test
    void liveClassTokensWebhooksIdempotentAttendanceAndRecordingSummary() throws Exception {
        String instructorToken = login("instructor@momyaz.local", "Instructor123!");
        String student1Token = login("student1@momyaz.local", "Student123!");
        String student2Token = login("student2@momyaz.local", "Student123!");

        String cs401Id = findCourseIdByCode(student1Token, "CS401");
        String student1Id = getJson("/api/v1/me", student1Token, 200).path("id").asText();

        JsonNode session = postJson("/api/v1/courses/" + cs401Id + "/live-sessions", instructorToken, Map.of(
                "title", "Live Raft Q&A",
                "description", "Interactive walkthrough",
                "scheduledStartAt", Instant.now().plus(1, ChronoUnit.HOURS).toString(),
                "scheduledEndAt", Instant.now().plus(2, ChronoUnit.HOURS).toString(),
                "allowStudentScreenShare", false
        ), 201);
        String sessionId = session.path("id").asText();
        String roomName = session.path("roomName").asText();

        postJson("/api/v1/live-sessions/" + sessionId + "/start", instructorToken, Map.of(), 200);

        // Authorized student gets non-host token without screen share
        JsonNode s1Join = postJson("/api/v1/live-sessions/" + sessionId + "/token", student1Token, Map.of(), 200);
        assertThat(s1Join.path("host").asBoolean()).isFalse();
        assertThat(s1Join.path("canScreenShare").asBoolean()).isFalse();

        // Unauthorized student2 is blocked
        postJson("/api/v1/live-sessions/" + sessionId + "/token", student2Token, Map.of(), 403);

        // Chat & whiteboard
        postJson("/api/v1/live-sessions/" + sessionId + "/chat", student1Token,
                Map.of("message", "Hello professor!"), 201);
        postJson("/api/v1/live-sessions/" + sessionId + "/whiteboard", student1Token,
                Map.of("eventType", "STROKE", "payloadJson", "{\"x\":10,\"y\":20}"), 201);

        // Unverified webhook is rejected with 401
        mockMvc.perform(post("/api/v1/webhooks/livekit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"ev-bad\",\"event\":\"participant_joined\"}"))
                .andExpect(status().isUnauthorized());

        // Verified webhooks with duplicate delivery + reconnection
        sendVerifiedLiveKitEvent("ev-join-1", "participant_joined", roomName, student1Id, 1_700_000_000L);
        sendVerifiedLiveKitEvent("ev-join-1", "participant_joined", roomName, student1Id, 1_700_000_000L); // duplicate!
        sendVerifiedLiveKitEvent("ev-leave-1", "participant_left", roomName, student1Id, 1_700_000_300L);   // +300s
        sendVerifiedLiveKitEvent("ev-join-2", "participant_joined", roomName, student1Id, 1_700_000_400L);  // reconnect
        sendVerifiedLiveKitEvent("ev-leave-2", "participant_left", roomName, student1Id, 1_700_000_600L);   // +200s

        JsonNode attendance = getJson("/api/v1/live-sessions/" + sessionId + "/attendance", instructorToken, 200);
        assertThat(attendance.size()).isEqualTo(1);
        assertThat(attendance.get(0).path("joinCount").asInt()).isEqualTo(2); // duplicate was NOT double-counted
        assertThat(attendance.get(0).path("totalDurationSeconds").asLong()).isEqualTo(500L);

        // Recording & summary
        JsonNode rec = postJson("/api/v1/live-sessions/" + sessionId + "/recordings/start", instructorToken, Map.of(), 201);
        String recordingId = rec.path("id").asText();
        JsonNode stopped = postJson("/api/v1/recordings/" + recordingId + "/stop", instructorToken, Map.of(), 200);
        assertThat(stopped.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(stopped.path("transcriptText").asText()).isNotBlank();
        assertThat(stopped.path("summary").path("timestamps").size()).isGreaterThanOrEqualTo(1);

        // Student1 can view recording summary; Student2 is forbidden
        getJson("/api/v1/recordings/" + recordingId, student1Token, 200);
        mockMvc.perform(get("/api/v1/recordings/" + recordingId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token))
                .andExpect(status().isForbidden());
    }

    private void sendVerifiedLiveKitEvent(String eventId, String eventType, String roomName, String identity, long createdAt) throws Exception {
        String rawBody = objectMapper.writeValueAsString(Map.of(
                "id", eventId,
                "event", eventType,
                "createdAt", createdAt,
                "room", Map.of("name", roomName),
                "participant", Map.of("identity", identity)
        ));
        String authJwt = liveKitProvider.signWebhookForTesting(rawBody);
        mockMvc.perform(post("/api/v1/webhooks/livekit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + authJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rawBody))
                .andExpect(status().isOk());
    }

    private String login(String email, String password) throws Exception {
        JsonNode res = postJson("/api/v1/auth/login", null, Map.of("email", email, "password", password), 200);
        return res.path("accessToken").asText();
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
        if (bearerToken != null) {
            req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode postJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        var req = post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) {
            req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode putJson(String path, String bearerToken, Object body, int expectedStatus) throws Exception {
        var req = put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        if (bearerToken != null) {
            req.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        }
        MvcResult res = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }
}
