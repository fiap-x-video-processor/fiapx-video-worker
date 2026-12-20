package com.fiapx.videoworker.domain.model;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;

import java.util.Objects;

public record VideoProcessingJob(
        String eventId,
        String correlationId,
        String videoId,
        String userId,
        String userEmail,
        String originalFilename,
        String rawS3Bucket,
        String rawS3Key,
        int fps,
        int receiveCount,
        int maxReceiveCount
) {
    public VideoProcessingJob {
        requireNonBlank(videoId, "videoId");
        requireNonBlank(userId, "userId");
        requireNonBlank(rawS3Bucket, "rawS3Bucket");
        requireNonBlank(rawS3Key, "rawS3Key");

        eventId = (eventId == null || eventId.isBlank()) ? videoId : eventId;
        correlationId = (correlationId == null || correlationId.isBlank()) ? eventId : correlationId;
        originalFilename = (originalFilename == null || originalFilename.isBlank()) ? rawS3Key : originalFilename;
        fps = fps <= 0 ? 1 : fps;
        receiveCount = Math.max(1, receiveCount);
        maxReceiveCount = Math.max(1, maxReceiveCount);
    }

    public String deterministicZipS3Key() {
        return "processed/" + userId + "/" + videoId + "/frames.zip";
    }

    public boolean isFinalAttempt() {
        return receiveCount >= maxReceiveCount;
    }

    public String resolvedExtension() {
        String ext = VideoFormat.extractExtension(originalFilename);
        if (ext == null) {
            ext = VideoFormat.extractExtension(rawS3Key);
        }
        return Objects.requireNonNullElse(ext, ".mp4");
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new PermanentVideoProcessingException(
                    "INVALID_JOB_PAYLOAD",
                    "Campo obrigatorio ausente no evento de video: " + fieldName
            );
        }
    }
}
