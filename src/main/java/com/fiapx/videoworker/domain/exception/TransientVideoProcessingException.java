package com.fiapx.videoworker.domain.exception;

public class TransientVideoProcessingException extends VideoProcessingException {

    public TransientVideoProcessingException(String errorCode, String message) {
        super(errorCode, message, false);
    }

    public TransientVideoProcessingException(String errorCode, String message, Throwable cause) {
        super(errorCode, message, false, cause);
    }
}
