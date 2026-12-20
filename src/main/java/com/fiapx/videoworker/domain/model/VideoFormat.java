package com.fiapx.videoworker.domain.model;

import java.util.Locale;
import java.util.Set;

public final class VideoFormat {

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            ".mp4", ".avi", ".mov", ".mkv", ".wmv", ".flv", ".webm"
    );

    private VideoFormat() {
    }

    public static boolean isSupported(String filename) {
        String ext = extractExtension(filename);
        return ext != null && SUPPORTED_EXTENSIONS.contains(ext);
    }

    public static String extractExtension(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        int lastSlash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
        String baseName = lastSlash >= 0 ? filename.substring(lastSlash + 1) : filename;
        int dotIndex = baseName.lastIndexOf('.');
        if (dotIndex <= 0 || dotIndex == baseName.length() - 1) {
            return null;
        }
        return baseName.substring(dotIndex).toLowerCase(Locale.ROOT);
    }

    public static Set<String> supportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }
}
