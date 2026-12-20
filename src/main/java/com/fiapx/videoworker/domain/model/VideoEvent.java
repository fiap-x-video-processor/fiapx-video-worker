package com.fiapx.videoworker.domain.model;

import java.time.Instant;

public record VideoEvent(
        String eventId,
        VideoEventType eventType,
        String version,
        String correlationId,
        Instant timestamp,
        String videoId,
        String userId,
        String userEmail,
        String originalFilename,
        VideoStatus status,
        String zipS3Key,
        int frameCount,
        String errorCode,
        String errorMessage
) {
    public static final String SCHEMA_VERSION = "1.0";

    public static VideoEvent processingStarted(String eventId, Instant timestamp, VideoProcessingJob job) {
        return new VideoEvent(
                eventId,
                VideoEventType.VIDEO_PROCESSING_STARTED,
                SCHEMA_VERSION,
                job.correlationId(),
                timestamp,
                job.videoId(),
                job.userId(),
                job.userEmail(),
                job.originalFilename(),
                VideoStatus.PROCESSING,
                null,
                0,
                null,
                null
        );
    }

    public static VideoEvent processed(
            String eventId,
            Instant timestamp,
            VideoProcessingJob job,
            String zipS3Key,
            int frameCount
    ) {
        return new VideoEvent(
                eventId,
                VideoEventType.VIDEO_PROCESSED,
                SCHEMA_VERSION,
                job.correlationId(),
                timestamp,
                job.videoId(),
                job.userId(),
                job.userEmail(),
                job.originalFilename(),
                VideoStatus.COMPLETED,
                zipS3Key,
                frameCount,
                null,
                null
        );
    }

    public static VideoEvent failed(
            String eventId,
            Instant timestamp,
            VideoProcessingJob job,
            String errorCode,
            String errorMessage
    ) {
        return new VideoEvent(
                eventId,
                VideoEventType.VIDEO_FAILED,
                SCHEMA_VERSION,
                job.correlationId(),
                timestamp,
                job.videoId(),
                job.userId(),
                job.userEmail(),
                job.originalFilename(),
                VideoStatus.FAILED,
                null,
                0,
                errorCode,
                errorMessage
        );
    }
}
