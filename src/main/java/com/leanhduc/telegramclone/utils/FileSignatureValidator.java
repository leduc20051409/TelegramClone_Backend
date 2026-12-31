package com.leanhduc.telegramclone.utils;

import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;

public final class FileSignatureValidator {

    private static final int HEADER_READ_SIZE = 32;

    private static final Map<String, Set<String>> MIME_TO_EXTENSIONS = Map.of(
            "image/jpeg", Set.of("jpg", "jpeg"),
            "image/png", Set.of("png"),
            "image/gif", Set.of("gif"),
            "image/webp", Set.of("webp"),
            "video/mp4", Set.of("mp4"),
            "video/quicktime", Set.of("mov"),
            "video/webm", Set.of("webm"),
            "application/pdf", Set.of("pdf"),
            "application/msword", Set.of("doc"),
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", Set.of("docx")
    );

    private static final Set<String> ALLOWED_IMAGE_MIME_TYPES = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/webp"
    );

    private FileSignatureValidator() {
    }

    public static void validate(MultipartFile file, String contentType, String normalizedExtension) {
        if (contentType == null || normalizedExtension == null) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        Set<String> expectedExtensions = MIME_TO_EXTENSIONS.get(contentType);
        if (expectedExtensions == null || !expectedExtensions.contains(normalizedExtension)) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        verifyMagicBytes(file, contentType);
    }

    public static void validateImage(MultipartFile file, String contentType) {
        if (contentType == null || !ALLOWED_IMAGE_MIME_TYPES.contains(contentType)) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        verifyMagicBytes(file, contentType);
    }

    private static void verifyMagicBytes(MultipartFile file, String contentType) {
        byte[] header = new byte[HEADER_READ_SIZE];
        int bytesRead;
        try (InputStream is = file.getInputStream()) {
            bytesRead = is.readNBytes(header, 0, HEADER_READ_SIZE);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.FILE_UPLOAD_FAILED);
        }

        if (!matchesSignature(header, bytesRead, contentType)) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
    }

    private static boolean matchesSignature(byte[] b, int len, String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> len >= 3
                    && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> len >= 8
                    && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                    && (b[4] & 0xFF) == 0x0D && (b[5] & 0xFF) == 0x0A
                    && (b[6] & 0xFF) == 0x1A && (b[7] & 0xFF) == 0x0A;
            case "image/gif" -> len >= 6
                    && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                    && (b[4] == '7' || b[4] == '9') && b[5] == 'a';
            case "image/webp" -> len >= 12
                    && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            case "video/mp4", "video/quicktime" -> len >= 8
                    && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p';
            case "video/webm" -> len >= 4
                    && (b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45
                    && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3;
            case "application/pdf" -> len >= 5
                    && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-';
            case "application/msword" -> len >= 8
                    && (b[0] & 0xFF) == 0xD0 && (b[1] & 0xFF) == 0xCF
                    && (b[2] & 0xFF) == 0x11 && (b[3] & 0xFF) == 0xE0
                    && (b[4] & 0xFF) == 0xA1 && (b[5] & 0xFF) == 0xB1
                    && (b[6] & 0xFF) == 0x1A && (b[7] & 0xFF) == 0xE1;
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> len >= 4
                    && b[0] == 'P' && b[1] == 'K'
                    && ((b[2] == 0x03 && b[3] == 0x04)
                        || (b[2] == 0x05 && b[3] == 0x06)
                        || (b[2] == 0x07 && b[3] == 0x08));
            default -> false;
        };
    }
}
