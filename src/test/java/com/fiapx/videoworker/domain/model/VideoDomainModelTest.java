package com.fiapx.videoworker.domain.model;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VideoDomainModelTest {

    @ParameterizedTest
    @ValueSource(strings = {"video.mp4", "CLIP.AVI", "aula.mov", "filme.mkv", "old.wmv", "stream.flv", "web.webm"})
    void shouldAcceptSupportedVideoFormats(String filename) {
        assertThat(VideoFormat.isSupported(filename)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"documento.pdf", "script.sh", "sem_extensao", ".hidden", "", "../../etc/passwd"})
    void shouldRejectUnsupportedVideoFormats(String filename) {
        assertThat(VideoFormat.isSupported(filename)).isFalse();
    }

    @Test
    void shouldBuildDeterministicZipKeyAndEvaluateFinalAttempt() {
        VideoProcessingJob job = new VideoProcessingJob(
                "evt-1",
                "corr-1",
                "vid-123",
                "usr-456",
                "user@fiap.com.br",
                "aula.mp4",
                "fiapx-videos-bucket",
                "raw/usr-456/vid-123/file.mp4",
                0,
                3,
                3
        );

        assertThat(job.deterministicZipS3Key()).isEqualTo("processed/usr-456/vid-123/frames.zip");
        assertThat(job.fps()).isEqualTo(1);
        assertThat(job.isFinalAttempt()).isTrue();
        assertThat(job.resolvedExtension()).isEqualTo(".mp4");
    }

    @Test
    void shouldFailWhenRequiredFieldsAreMissing() {
        assertThatThrownBy(() -> new VideoProcessingJob(
                "evt-1", "corr-1", " ", "usr-1", "u@fiap.com", "a.mp4", "bucket", "raw/a.mp4", 1, 1, 3
        ))
                .isInstanceOf(PermanentVideoProcessingException.class)
                .hasMessageContaining("videoId");
    }
}
