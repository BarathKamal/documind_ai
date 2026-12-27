package com.documind.util;

import com.documind.entity.Document;
import com.documind.exception.InvalidFileException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static com.documind.exception.InvalidFileException.Kind.INVALID;
import static com.documind.exception.InvalidFileException.Kind.TOO_LARGE;
import static com.documind.exception.InvalidFileException.Kind.UNSUPPORTED;

@Component
public class FileValidator {

    public record ValidatedFile(String filename, String mimeType, long sizeBytes) {}

    private static final String PDF_MIME = "application/pdf";
    private static final String DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String TXT_MIME = "text/plain";

    public ValidatedFile validate(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new InvalidFileException(INVALID, "The file must not be empty.");
        }
        if (file.getSize() > Document.MAX_SIZE_BYTES) {
            throw new InvalidFileException(TOO_LARGE, "The file must be at most 10 MB.");
        }

        String filename = sanitizeFilename(file.getOriginalFilename());
        String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String mimeType = switch (extension) {
            case "pdf" -> PDF_MIME;
            case "docx" -> DOCX_MIME;
            case "txt" -> TXT_MIME;
            default -> throw new InvalidFileException(UNSUPPORTED, "Only PDF, DOCX and TXT files are supported.");
        };
        validateDeclaredType(file.getContentType(), mimeType);

        try {
            switch (extension) {
                case "pdf" -> validatePdf(file);
                case "docx" -> validateDocx(file);
                case "txt" -> validateText(file);
                default -> throw new IllegalStateException("Unexpected validated extension");
            }
        } catch (IOException exception) {
            throw new InvalidFileException(INVALID, "The file could not be read or its content is invalid.");
        }
        return new ValidatedFile(filename, mimeType, file.getSize());
    }

    private String sanitizeFilename(String original) {
        if (original == null) {
            throw new InvalidFileException(INVALID, "A filename is required.");
        }
        String normalized = original.replace('\\', '/');
        String filename = normalized.substring(normalized.lastIndexOf('/') + 1)
                .replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").strip();
        int extensionStart = filename.lastIndexOf('.');
        if (filename.length() > 255 || extensionStart <= 0 || extensionStart == filename.length() - 1) {
            throw new InvalidFileException(INVALID, "The filename must contain a valid extension and be at most 255 characters.");
        }
        return filename;
    }

    private void validateDeclaredType(String declared, String expected) {
        if (declared == null || declared.isBlank()) {
            return;
        }
        String mediaType = declared.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!mediaType.equals(expected) && !mediaType.equals("application/octet-stream")
                && !(expected.equals(DOCX_MIME) && mediaType.equals("application/zip"))) {
            throw new InvalidFileException(UNSUPPORTED, "The declared content type does not match the file extension.");
        }
    }

    private void validatePdf(MultipartFile file) throws IOException {
        byte[] signature = "%PDF-".getBytes(StandardCharsets.US_ASCII);
        try (InputStream input = file.getInputStream()) {
            if (!Arrays.equals(input.readNBytes(signature.length), signature)) {
                throw new InvalidFileException(INVALID, "The file does not have a valid PDF signature.");
            }
        }
    }

    private void validateDocx(MultipartFile file) throws IOException {
        Path temporary = Files.createTempFile("documind-validation-", ".docx");
        try {
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            // Inspect the ZIP directory without extracting untrusted archive entries.
            try (ZipFile archive = new ZipFile(temporary.toFile())) {
                ZipEntry contentTypes = archive.getEntry("[Content_Types].xml");
                ZipEntry document = archive.getEntry("word/document.xml");
                if (contentTypes == null || contentTypes.isDirectory() || document == null || document.isDirectory()) {
                    throw new InvalidFileException(INVALID, "The file is not a valid DOCX document.");
                }
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void validateText(MultipartFile file) throws IOException {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        try (var reader = new InputStreamReader(file.getInputStream(), decoder)) {
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                for (int i = 0; i < count; i++) {
                    char character = buffer[i];
                    if (Character.isISOControl(character) && character != '\t' && character != '\n'
                            && character != '\r' && character != '\f') {
                        throw new InvalidFileException(INVALID, "TXT files must contain plain UTF-8 text.");
                    }
                }
            }
        }
    }
}
