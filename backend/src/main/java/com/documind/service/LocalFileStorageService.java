package com.documind.service;

import com.documind.exception.DocumentLifecycleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import static com.documind.exception.DocumentLifecycleException.Kind.STORAGE_FAILURE;

@Service
public class LocalFileStorageService implements FileStorageService {

    private final Path directory;

    public LocalFileStorageService(@Value("${documind.storage.directory}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    public String store(MultipartFile file) {
        String key = UUID.randomUUID().toString();
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, "upload-", ".tmp");
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(temporary, pathFor(key));
            return key;
        } catch (IOException exception) {
            throw new DocumentLifecycleException(STORAGE_FAILURE);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException exception) {
                    // A failed temporary write has no published storage key.
                }
            }
        }
    }

    @Override
    public Resource load(String storageKey) {
        Path path = pathFor(storageKey);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new DocumentLifecycleException(STORAGE_FAILURE);
        }
        return new FileSystemResource(path);
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(pathFor(storageKey));
        } catch (IOException exception) {
            throw new DocumentLifecycleException(STORAGE_FAILURE);
        }
    }

    private Path pathFor(String key) {
        try {
            if (!UUID.fromString(key).toString().equals(key)) {
                throw new IllegalArgumentException();
            }
            return directory.resolve(key);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new DocumentLifecycleException(STORAGE_FAILURE);
        }
    }
}
