package com.momyaz.live.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * LiveKit server integration adapter.
 * - Generates LiveKit-compatible HS256 JWT access tokens with video & screen-share grants.
 * - Verifies LiveKit webhook signatures (HS256 JWT + SHA-256 body digest).
 * - Calls LiveKit RoomService & Egress Twirp APIs when LIVEKIT_PROVIDER=livekit,
 *   or runs locally in deterministic fake mode when LIVEKIT_PROVIDER=fake.
 */
@Component
public class LiveKitProviderImpl implements LiveKitProvider {

    private static final Logger log = LoggerFactory.getLogger(LiveKitProviderImpl.class);

    private final MomyazProperties properties;
    private final RestClient restClient;

    public LiveKitProviderImpl(MomyazProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public RoomToken createRoomToken(
            String roomName,
            String participantIdentity,
            String participantName,
            boolean host,
            boolean canScreenShare) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        ensureCredentialsIfReal(cfg);

        List<String> publishSources = new ArrayList<>(List.of("camera", "microphone"));
        if (host || canScreenShare) {
            publishSources.add("screen_share");
            publishSources.add("screen_share_audio");
        }

        Map<String, Object> videoGrant = new LinkedHashMap<>();
        videoGrant.put("room", roomName);
        videoGrant.put("roomJoin", true);
        videoGrant.put("roomAdmin", host);
        videoGrant.put("canPublish", true);
        videoGrant.put("canSubscribe", true);
        videoGrant.put("canPublishData", true);
        videoGrant.put("canPublishSources", publishSources);

        Instant now = Instant.now();
        String jwt = Jwts.builder()
                .issuer(cfg.getApiKey())
                .subject(participantIdentity)
                .claim("name", participantName)
                .claim("video", videoGrant)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(7200)))
                .signWith(signingKey(cfg))
                .compact();

        return new RoomToken(jwt, cfg.getUrl(), roomName, host, host || canScreenShare, cfg.getProvider());
    }

    @Override
    public void muteParticipant(String roomName, String participantIdentity) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        if (isFake(cfg)) {
            log.debug("[FakeLiveKit] Muted participant={} in room={}", participantIdentity, roomName);
            return;
        }
        callTwirp(cfg, "/twirp/livekit.RoomService/MutePublishedTrack", Map.of(
                "room", roomName,
                "identity", participantIdentity,
                "muted", true
        ));
    }

    @Override
    public void removeParticipant(String roomName, String participantIdentity) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        if (isFake(cfg)) {
            log.debug("[FakeLiveKit] Removed participant={} from room={}", participantIdentity, roomName);
            return;
        }
        callTwirp(cfg, "/twirp/livekit.RoomService/RemoveParticipant", Map.of(
                "room", roomName,
                "identity", participantIdentity
        ));
    }

    @Override
    public String startRecording(String roomName) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        if (isFake(cfg)) {
            return "EG_FAKE_" + UUID.randomUUID().toString().substring(0, 12);
        }
        JsonNode response = callTwirpForJson(cfg, "/twirp/livekit.Egress/StartRoomCompositeEgress", Map.of(
                "room_name", roomName,
                "audio_only", false,
                "file_outputs", List.of(Map.of(
                        "file_type", "MP4",
                        "filepath", "recordings/" + roomName + "/{time}.mp4"
                ))
        ));
        String egressId = response != null ? response.path("egress_id").asText(null) : null;
        if (egressId == null || egressId.isBlank()) {
            throw ApiException.serviceUnavailable("LIVEKIT_EGRESS_ERROR",
                    "LiveKit did not return a valid egress_id when starting recording");
        }
        return egressId;
    }

    @Override
    public void stopRecording(String egressId) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        if (isFake(cfg)) {
            log.debug("[FakeLiveKit] Stopped recording egressId={}", egressId);
            return;
        }
        if (egressId == null || egressId.isBlank()) {
            throw ApiException.badRequest("Recording does not have a valid provider egress ID");
        }
        callTwirpForJson(cfg, "/twirp/livekit.Egress/StopEgress", Map.of("egress_id", egressId));
    }

    @Override
    public boolean verifyWebhook(String authorizationHeader, String rawBody) {
        if (authorizationHeader == null || authorizationHeader.isBlank() || rawBody == null) {
            return false;
        }
        String token = authorizationHeader.startsWith("Bearer ")
                ? authorizationHeader.substring(7).trim()
                : authorizationHeader.trim();
        MomyazProperties.Livekit cfg = properties.getLivekit();
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey(cfg))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!Objects.equals(cfg.getApiKey(), claims.getIssuer())) {
                return false;
            }
            String claimedSha256 = claims.get("sha256", String.class);
            String computedSha256 = sha256Base64(rawBody);
            return Objects.equals(claimedSha256, computedSha256);
        } catch (Exception ex) {
            log.warn("LiveKit webhook verification failed: {}", ex.getMessage());
            return false;
        }
    }

    @Override
    public String signWebhookForTesting(String rawBody) {
        MomyazProperties.Livekit cfg = properties.getLivekit();
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(cfg.getApiKey())
                .claim("sha256", sha256Base64(rawBody))
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(signingKey(cfg))
                .compact();
    }

    private void callTwirp(MomyazProperties.Livekit cfg, String path, Map<String, Object> body) {
        callTwirpForJson(cfg, path, body);
    }

    private JsonNode callTwirpForJson(MomyazProperties.Livekit cfg, String path, Map<String, Object> body) {
        ensureCredentialsIfReal(cfg);
        Instant now = Instant.now();
        String adminJwt = Jwts.builder()
                .issuer(cfg.getApiKey())
                .claim("video", Map.of("roomAdmin", true, "roomRecord", true))
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(120)))
                .signWith(signingKey(cfg))
                .compact();
        try {
            return restClient.post()
                    .uri(cfg.getHttpUrl() + path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception ex) {
            log.error("LiveKit API call {} failed: {}", path, ex.getMessage());
            throw ApiException.serviceUnavailable("LIVEKIT_UNAVAILABLE",
                    "Live video provider is currently unavailable. Core LMS features remain operational.");
        }
    }

    private boolean isFake(MomyazProperties.Livekit cfg) {
        return !"livekit".equalsIgnoreCase(cfg.getProvider());
    }

    private void ensureCredentialsIfReal(MomyazProperties.Livekit cfg) {
        if (!isFake(cfg) && (cfg.getApiKey() == null || cfg.getApiKey().isBlank()
                || cfg.getApiSecret() == null || cfg.getApiSecret().length() < 32
                || cfg.getHttpUrl() == null || cfg.getHttpUrl().isBlank())) {
            throw ApiException.serviceUnavailable("LIVEKIT_UNAVAILABLE",
                    "LiveKit credentials are not configured");
        }
    }

    private SecretKey signingKey(MomyazProperties.Livekit cfg) {
        String secret = cfg.getApiSecret();
        if (secret == null || secret.length() < 32) {
            secret = "devsecret-momyaz-livekit-key-at-least-32-chars";
        }
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private String sha256Base64(String body) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(md.digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
