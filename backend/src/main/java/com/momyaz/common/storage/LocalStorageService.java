package com.momyaz.common.storage;

import com.momyaz.common.api.ApiException;
import com.momyaz.common.config.MomyazProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "momyaz.storage.provider", havingValue = "local")
public class LocalStorageService implements StorageService {

    private final Path rootDir;

    public LocalStorageService(MomyazProperties properties) {
        this.rootDir = Path.of(properties.getStorage().getLocalDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not initialize local storage directory", ex);
        }
    }

    private Path resolveSafe(String key) {
        Path resolved = rootDir.resolve(key).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw ApiException.badRequest("Invalid storage key");
        }
        return resolved;
    }

    @Override
    public void putObject(String key, byte[] content, String contentType) {
        try {
            Path target = resolveSafe(key);
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException ex) {
            throw ApiException.serviceUnavailable("STORAGE_UNAVAILABLE", "Failed to store file locally");
        }
    }

    @Override
    public byte[] getObject(String key) {
        Path target = resolveSafe(key);
        if (!Files.exists(target)) {
            throw ApiException.notFound("Stored file not found");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException ex) {
            throw ApiException.serviceUnavailable("STORAGE_UNAVAILABLE", "Failed to read stored file");
        }
    }

    @Override
    public void deleteObject(String key) {
        try {
            Files.deleteIfExists(resolveSafe(key));
        } catch (IOException ignored) {
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.exists(resolveSafe(key));
    }
}
