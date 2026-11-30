package com.momyaz.common.storage;

public interface StorageService {

    void putObject(String key, byte[] content, String contentType);

    byte[] getObject(String key);

    void deleteObject(String key);

    boolean exists(String key);
}
