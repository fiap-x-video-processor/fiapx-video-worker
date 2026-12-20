package com.fiapx.videoworker.domain.exception;

public abstract class VideoProcessingException extends RuntimeException {

    private final String errorCode;
    private final boolean permanent;

    protected VideoProcessingException(String errorCode, String message, boolean permanent) {
        super(message);
        this.errorCode = errorCode;
        this.permanent = permanent;
    }

    protected VideoProcessingException(String errorCode, String message, boolean permanent, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.permanent = permanent;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public boolean isPermanent() {
        return permanent;
    }
}
