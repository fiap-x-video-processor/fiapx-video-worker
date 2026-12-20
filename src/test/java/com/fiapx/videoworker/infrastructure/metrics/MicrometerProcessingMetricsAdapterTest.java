package com.fiapx.videoworker.infrastructure.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerProcessingMetricsAdapterTest {

    @Test
    void shouldRecordSuccessFailureDurationAndIdempotentMetrics() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerProcessingMetricsAdapter adapter = new MicrometerProcessingMetricsAdapter(registry);

        adapter.recordFfmpegDuration(Duration.ofMillis(1250));
        adapter.recordSuccess(12);
        adapter.recordFailure("FFMPEG_INVALID_VIDEO", true);
        adapter.recordIdempotentSkip();

        assertThat(registry.get("fiapx_ffmpeg_duration_seconds").timer().count()).isEqualTo(1);
        assertThat(registry.get("fiapx_videos_processed_total").tag("status", "success").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("fiapx_frames_extracted_total").counter().count()).isEqualTo(12.0);
        assertThat(registry.get("fiapx_videos_processed_total").tag("status", "failed").tag("error_code", "FFMPEG_INVALID_VIDEO").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("fiapx_videos_idempotent_skipped_total").counter().count()).isEqualTo(1.0);
    }
}
