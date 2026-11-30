package com.momyaz.live.provider;

public interface TranscriptionProvider {

    String transcribeAudio(String sessionTitle, byte[] audioBytes, String contentType);
}
