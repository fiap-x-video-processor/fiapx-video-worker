package com.fiapx.videoworker.domain.model;

public enum VideoEventType {
    VIDEO_PROCESSING_STARTED("video.processing.started"),
    VIDEO_PROCESSED("video.processed"),
    VIDEO_FAILED("video.failed");

    private final String value;

    VideoEventType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
