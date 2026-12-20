package com.fiapx.videoworker.domain.gateway;

import java.time.Duration;

public interface ProcessingMetricsGateway {

    void recordFfmpegDuration(Duration duration);

    void recordSuccess(int frameCount);

    void recordFailure(String errorCode, boolean permanent);

    void recordIdempotentSkip();
}
