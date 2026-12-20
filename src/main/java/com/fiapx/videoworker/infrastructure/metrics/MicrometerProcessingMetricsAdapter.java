package com.fiapx.videoworker.infrastructure.metrics;

import com.fiapx.videoworker.domain.gateway.ProcessingMetricsGateway;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class MicrometerProcessingMetricsAdapter implements ProcessingMetricsGateway {

    private final MeterRegistry meterRegistry;
    private final Timer ffmpegDurationTimer;
    private final Counter successCounter;
    private final Counter framesExtractedCounter;
    private final Counter idempotentSkippedCounter;

    public MicrometerProcessingMetricsAdapter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.ffmpegDurationTimer = Timer.builder("fiapx_ffmpeg_duration_seconds")
                .description("Tempo gasto na extracao de frames via FFmpeg")
                .register(meterRegistry);
        this.successCounter = Counter.builder("fiapx_videos_processed_total")
                .tag("status", "success")
                .description("Total de videos processados pelo worker")
                .register(meterRegistry);
        this.framesExtractedCounter = Counter.builder("fiapx_frames_extracted_total")
                .description("Total de frames PNG extraidos dos videos")
                .register(meterRegistry);
        this.idempotentSkippedCounter = Counter.builder("fiapx_videos_idempotent_skipped_total")
                .description("Total de mensagens ignoradas por idempotencia (ZIP ja existente)")
                .register(meterRegistry);
    }

    @Override
    public void recordFfmpegDuration(Duration duration) {
        ffmpegDurationTimer.record(duration);
    }

    @Override
    public void recordSuccess(int frameCount) {
        successCounter.increment();
        if (frameCount > 0) {
            framesExtractedCounter.increment(frameCount);
        }
    }

    @Override
    public void recordFailure(String errorCode, boolean permanent) {
        Counter.builder("fiapx_videos_processed_total")
                .tag("status", "failed")
                .tag("error_code", errorCode != null ? errorCode : "UNKNOWN")
                .tag("permanent", String.valueOf(permanent))
                .description("Total de videos processados pelo worker")
                .register(meterRegistry)
                .increment();
    }

    @Override
    public void recordIdempotentSkip() {
        idempotentSkippedCounter.increment();
    }
}
