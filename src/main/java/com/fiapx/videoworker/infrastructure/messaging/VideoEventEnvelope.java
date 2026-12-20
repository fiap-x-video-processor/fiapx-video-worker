package com.fiapx.videoworker.infrastructure.messaging;

import com.fiapx.videoworker.domain.model.VideoEvent;

public record VideoEventEnvelope(
        String eventId,
        String eventType,
        String version,
        String correlationId,
        String timestamp,
        Payload payload
) {
    public record Payload(
            String videoId,
            String userId,
            String userEmail,
            String originalFilename,
            String status,
            String zipS3Key,
            int frameCount,
            String errorCode,
            String errorMessage
    ) {
    }

    public static VideoEventEnvelope fromDomain(VideoEvent event) {
        return new VideoEventEnvelope(
                event.eventId(),
                event.eventType().value(),
                event.version(),
                event.correlationId(),
                event.timestamp().toString(),
                new Payload(
                        event.videoId(),
                        event.userId(),
                        event.userEmail(),
                        event.originalFilename(),
                        event.status().name(),
                        event.zipS3Key(),
                        event.frameCount(),
                        event.errorCode(),
                        event.errorMessage()
                )
        );
    }
}
