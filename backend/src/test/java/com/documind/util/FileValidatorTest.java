package com.documind.util;

import com.documind.entity.Document;
import com.documind.exception.InvalidFileException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileValidatorTest {

    private final FileValidator validator = new FileValidator();

    @Test
    void acceptsPdfAndSanitizesFilename() {
        var validated = validator.validate(file("C:\\fakepath\\policy.PDF", "application/pdf", "%PDF-1.7"));
        assertThat(validated.filename()).isEqualTo("policy.PDF");
        assertThat(validated.mimeType()).isEqualTo("application/pdf");
    }

    @Test
    void acceptsValidDocxContainerAndUtf8Text() throws IOException {
        String mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        var docx = new MockMultipartFile("file", "policy.docx", "application/zip",
                archive("[Content_Types].xml", "word/document.xml"));
        assertThat(validator.validate(docx).mimeType()).isEqualTo(mime);
        assertThat(validator.validate(file("notes.txt", "text/plain; charset=UTF-8", "Leave — 24 days\n"))
                .mimeType()).isEqualTo("text/plain");
    }

    @Test
    void enforcesSizeAtExactBoundary() {
        byte[] maximum = new byte[(int) Document.MAX_SIZE_BYTES];
        byte[] header = "%PDF-".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, maximum, 0, header.length);
        assertThat(validator.validate(new MockMultipartFile("file", "large.pdf", "application/pdf", maximum))
                .sizeBytes()).isEqualTo(Document.MAX_SIZE_BYTES);
        var tooLarge = new MockMultipartFile("file", "over.pdf", "application/pdf",
                new byte[(int) Document.MAX_SIZE_BYTES + 1]);
        assertKind(tooLarge, InvalidFileException.Kind.TOO_LARGE);
        assertKind(file("empty.txt", "text/plain", ""), InvalidFileException.Kind.INVALID);
    }

    @Test
    void rejectsWrongExtensionMimeAndSignature() throws IOException {
        assertKind(file("script.exe", "application/octet-stream", "abc"), InvalidFileException.Kind.UNSUPPORTED);
        assertKind(file("file.pdf", "text/plain", "%PDF-1.7"), InvalidFileException.Kind.UNSUPPORTED);
        assertKind(file("file.pdf", "application/pdf", "not PDF"), InvalidFileException.Kind.INVALID);
        assertKind(new MockMultipartFile("file", "fake.docx", "application/zip", archive("file.txt")),
                InvalidFileException.Kind.INVALID);
        assertKind(new MockMultipartFile("file", "bad.txt", "text/plain", new byte[]{0, 1, 2}),
                InvalidFileException.Kind.INVALID);
        assertKind(new MockMultipartFile("file", "bad.txt", "text/plain", new byte[]{(byte) 0xC3, 0x28}),
                InvalidFileException.Kind.INVALID);
    }

    private void assertKind(MockMultipartFile file, InvalidFileException.Kind kind) {
        assertThatThrownBy(() -> validator.validate(file))
                .isInstanceOfSatisfying(InvalidFileException.class, exception -> assertThat(exception.getKind()).isEqualTo(kind));
    }

    private MockMultipartFile file(String filename, String mimeType, String content) {
        return new MockMultipartFile("file", filename, mimeType, content.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] archive(String... names) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(buffer)) {
            for (String name : names) {
                archive.putNextEntry(new ZipEntry(name));
                archive.write("<document/>".getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
        }
        return buffer.toByteArray();
    }
}
