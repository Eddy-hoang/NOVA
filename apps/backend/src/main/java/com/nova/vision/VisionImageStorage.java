package com.nova.vision;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Local filesystem image store scoped under {@code nova.vision.storage-dir} with path-traversal
 * guards. Stores only non-raw-DB binary assets for Vision gallery captures and Face Monitor.
 */
@Component
public class VisionImageStorage {

    private final Path baseDir;

    public VisionImageStorage(@Value("${nova.vision.storage-dir:data/vision}") String storageDir) {
        this.baseDir = Path.of(storageDir).toAbsolutePath().normalize();
    }

    public String saveImage(
            UUID tenantId, String category, UUID id, String mimeType, byte[] bytes) {
        String ext = extensionForMime(mimeType);
        String relative = tenantId + "/" + category + "/" + id + ext;
        Path target = resolveSafe(relative);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            return relative;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist vision image: " + ex.getMessage(), ex);
        }
    }

    public Optional<byte[]> loadImage(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return Optional.empty();
        }
        Path target = resolveSafe(relativePath);
        if (!Files.isRegularFile(target)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(target));
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    public void deleteImage(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafe(relativePath));
        } catch (IOException ignored) {
        }
    }

    private Path resolveSafe(String relativePath) {
        Path resolved = baseDir.resolve(relativePath).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new IllegalArgumentException("Invalid vision storage path.");
        }
        return resolved;
    }

    private static String extensionForMime(String mimeType) {
        return switch (mimeType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }
}
