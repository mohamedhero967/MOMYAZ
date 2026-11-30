package com.momyaz.ai.provider;

public interface EmbeddingProvider {

    float[] embed(String text);
}
