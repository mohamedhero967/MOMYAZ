package com.momyaz.video.provider;

import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.common.storage.StorageService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Default local/S3-backed video streaming provider with short-lived HMAC-signed playback tokens.
 * Production deployments can swap in Cloudflare Stream or Mux by implementing VideoProvider.
 */
@Component
public class LocalStreamVideoProvider implements VideoProvider {

    private final StorageService storageService;
    private final SecretKey signingKey;
    private final String providerName;

    public LocalStreamVideoProvider(StorageService storageService, MomyazProperties properties) {
        this.storageService = storageService;
        this.providerName = properties.getVideo().getProvider();
        this.signingKey = Keys.hmacShaKeyFor(properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String getProviderName() {
        return providerName;
    }

    @Override
    public String storeUploadedVideo(String storageKey, byte[] content, String contentType) {
        storageService.putObject(storageKey, content, contentType);
        return "vid_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    @Override
    public void deleteVideo(String storageKey, String providerVideoId) {
        if (storageKey != null) {
            storageService.deleteObject(storageKey);
        }
    }

    @Override
    public PlaybackGrant createPlaybackGrant(UUID videoId, UUID userId, long ttlSeconds) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(ttlSeconds);
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("type", "video_playback")
                .claim("videoId", videoId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
        String url = "/api/v1/videos/stream/" + videoId + "?token=" + token;
        return new PlaybackGrant(url, token, expiresAt, providerName);
    }

    @Override
    public void verifyPlaybackToken(UUID videoId, String token) {
        if (token == null || token.isBlank()) {
            throw ApiException.unauthorized("Playback token is required");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!"video_playback".equals(claims.get("type", String.class))) {
                throw ApiException.unauthorized("Invalid playback token type");
            }
            if (!videoId.toString().equals(claims.get("videoId", String.class))) {
                throw ApiException.forbidden("Playback token does not match requested video");
            }
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.unauthorized("Playback token is invalid or expired");
        }
    }

    @Override
    public byte[] readVideoBytes(String storageKey) {
        return storageService.getObject(storageKey);
    }
}
