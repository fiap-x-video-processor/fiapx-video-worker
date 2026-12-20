package com.fiapx.videoworker.domain.exception;

public class PermanentVideoProcessingException extends VideoProcessingException {

    public PermanentVideoProcessingException(String errorCode, String message) {
        super(errorCode, message, true);
    }

    public PermanentVideoProcessingException(String errorCode, String message, Throwable cause) {
        super(errorCode, message, true, cause);
    }
}
