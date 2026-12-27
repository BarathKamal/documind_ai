package com.documind.service;

import com.documind.exception.DocumentLifecycleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalFileStorageServiceTest {

    @TempDir
    Path directory;

    @Test
    void storesOriginalBytesUnderDistinctOpaqueKeysAndDeletesIdempotently() throws Exception {
        LocalFileStorageService storage = new LocalFileStorageService(directory.toString());
        byte[] content = "Private policy text".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "../../policy.txt", "text/plain", content);
        String firstKey = storage.store(file);
        String secondKey = storage.store(file);

        assertThat(firstKey).isNotEqualTo(secondKey).doesNotContain("policy", "/", "\\");
        try (var input = storage.load(firstKey).getInputStream()) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }
        storage.delete(firstKey);
        storage.delete(firstKey);
        assertThat(Files.exists(directory.resolve(firstKey))).isFalse();
        assertThat(Files.exists(directory.resolve(secondKey))).isTrue();
    }

    @Test
    void rejectsTraversalAndMissingFiles() {
        LocalFileStorageService storage = new LocalFileStorageService(directory.toString());
        assertThatThrownBy(() -> storage.load("../private.txt")).isInstanceOf(DocumentLifecycleException.class);
        assertThatThrownBy(() -> storage.delete("../private.txt")).isInstanceOf(DocumentLifecycleException.class);
        assertThatThrownBy(() -> storage.load("00000000-0000-0000-0000-000000000001"))
                .isInstanceOf(DocumentLifecycleException.class);
    }
}
