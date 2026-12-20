package com.fiapx.videoworker.interfaces.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VideoUploadedMessage(
        String eventId,
        String eventType,
        String version,
        String correlationId,
        String timestamp,
        Payload payload
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Payload(
            String videoId,
            String userId,
            String userEmail,
            String originalFilename,
            String rawS3Bucket,
            String rawS3Key,
            Integer fps
    ) {
    }
}
