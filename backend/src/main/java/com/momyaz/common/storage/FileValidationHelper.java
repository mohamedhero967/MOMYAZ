package com.momyaz.common.storage;

import com.momyaz.common.api.ApiException;
import java.util.Locale;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

public final class FileValidationHelper {

    public static final Set<String> MATERIAL_EXTENSIONS = Set.of(
            "pdf", "pptx", "ppt", "docx", "txt", "md", "png", "jpg", "jpeg", "zip"
    );

    public static final Set<String> SUBMISSION_EXTENSIONS = Set.of(
            "pdf", "docx", "doc", "txt", "md", "zip", "png", "jpg", "jpeg", "java", "py", "js", "ts", "dart"
    );

    private FileValidationHelper() {}

    public static String validateAndExtractFilename(MultipartFile file, long maxBytes, Set<String> allowedExtensions) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Uploaded file must not be empty");
        }
        if (file.getSize() > maxBytes) {
            throw ApiException.badRequest("File exceeds maximum allowed size of " + (maxBytes / (1024 * 1024)) + " MB");
        }
        String rawName = file.getOriginalFilename();
        if (rawName == null || rawName.isBlank()) {
            throw ApiException.badRequest("File must have a valid filename");
        }
        String cleanName = rawName.replace("\\", "/");
        int slash = cleanName.lastIndexOf('/');
        if (slash >= 0) {
            cleanName = cleanName.substring(slash + 1);
        }
        String ext = extractExtension(cleanName);
        if (ext.isEmpty() || !allowedExtensions.contains(ext)) {
            throw ApiException.badRequest("Unsupported file type '." + ext + "'. Allowed: " + allowedExtensions);
        }
        return cleanName;
    }

    public static String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
