package com.fiapx.videoworker.application.usecase;

public enum ProcessOutcome {
    ACK_SUCCESS(true),
    ACK_IDEMPOTENT(true),
    ACK_PERMANENT_FAILURE(true),
    NACK_FOR_RETRY(false);

    private final boolean shouldAck;

    ProcessOutcome(boolean shouldAck) {
        this.shouldAck = shouldAck;
    }

    public boolean shouldAck() {
        return shouldAck;
    }
}
