package com.momyaz.video.provider;

import java.time.Instant;
import java.util.UUID;

public interface VideoProvider {

    String getProviderName();

    String storeUploadedVideo(String storageKey, byte[] content, String contentType);

    void deleteVideo(String storageKey, String providerVideoId);

    PlaybackGrant createPlaybackGrant(UUID videoId, UUID userId, long ttlSeconds);

    void verifyPlaybackToken(UUID videoId, String token);

    byte[] readVideoBytes(String storageKey);

    record PlaybackGrant(String playbackUrl, String playbackToken, Instant expiresAt, String providerName) {}
}
