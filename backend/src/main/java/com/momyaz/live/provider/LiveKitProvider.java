package com.momyaz.live.provider;

public interface LiveKitProvider {

    RoomToken createRoomToken(
            String roomName,
            String participantIdentity,
            String participantName,
            boolean host,
            boolean canScreenShare);

    void muteParticipant(String roomName, String participantIdentity);

    void removeParticipant(String roomName, String participantIdentity);

    String startRecording(String roomName);

    void stopRecording(String egressId);

    boolean verifyWebhook(String authorizationHeader, String rawBody);

    String signWebhookForTesting(String rawBody);

    record RoomToken(
            String token,
            String wsUrl,
            String roomName,
            boolean host,
            boolean canScreenShare,
            String providerMode
    ) {}
}
