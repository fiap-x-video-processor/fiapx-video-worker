package com.fiapx.videoworker.application.usecase;

import com.fiapx.videoworker.application.port.ClockPort;
import com.fiapx.videoworker.application.port.IdGeneratorPort;
import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.ArchiveCompressorGateway;
import com.fiapx.videoworker.domain.gateway.FrameExtractorGateway;
import com.fiapx.videoworker.domain.gateway.ProcessingMetricsGateway;
import com.fiapx.videoworker.domain.gateway.VideoEventPublisher;
import com.fiapx.videoworker.domain.gateway.VideoStorageGateway;
import com.fiapx.videoworker.domain.gateway.WorkspaceManager;
import com.fiapx.videoworker.domain.model.VideoEvent;
import com.fiapx.videoworker.domain.model.VideoEventType;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;
import com.fiapx.videoworker.domain.model.VideoStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcessVideoUseCaseImplTest {

    @Mock
    private VideoStorageGateway storageGateway;
    @Mock
    private FrameExtractorGateway frameExtractorGateway;
    @Mock
    private ArchiveCompressorGateway archiveCompressorGateway;
    @Mock
    private VideoEventPublisher eventPublisher;
    @Mock
    private WorkspaceManager workspaceManager;
    @Mock
    private ProcessingMetricsGateway metricsGateway;
    @Mock
    private ClockPort clockPort;
    @Mock
    private IdGeneratorPort idGeneratorPort;

    private ProcessVideoUseCaseImpl useCase;

    private static final String OUTPUT_BUCKET = "fiapx-videos-bucket";
    private static final Instant FIXED_TIME = Instant.parse("2026-12-11T21:00:00Z");

    @BeforeEach
    void setUp() {
        useCase = new ProcessVideoUseCaseImpl(
                storageGateway,
                frameExtractorGateway,
                archiveCompressorGateway,
                eventPublisher,
                workspaceManager,
                metricsGateway,
                clockPort,
                idGeneratorPort,
                OUTPUT_BUCKET
        );
    }

    @Test
    void shouldProcessVideoSuccessfullyAndPublishEvents() {
        VideoProcessingJob job = sampleJob(1, 3);
        Path workspace = Path.of("/tmp/ws-1");
        Path frame1 = workspace.resolve("frames/frame_0001.png");
        Path frame2 = workspace.resolve("frames/frame_0002.png");
        Path zipPath = workspace.resolve("frames.zip");

        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(false);
        when(idGeneratorPort.generate()).thenReturn("evt-start", "evt-done");
        when(clockPort.now()).thenReturn(FIXED_TIME, FIXED_TIME, FIXED_TIME.plusSeconds(2), FIXED_TIME.plusSeconds(3));
        when(workspaceManager.createWorkspace(job.videoId())).thenReturn(workspace);
        when(frameExtractorGateway.extractFrames(workspace.resolve("input.mp4"), workspace.resolve("frames"), 1))
                .thenReturn(List.of(frame1, frame2));
        when(archiveCompressorGateway.compressToZip(List.of(frame1, frame2), zipPath)).thenReturn(zipPath);

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_SUCCESS);
        verify(storageGateway).downloadVideo(job.rawS3Bucket(), job.rawS3Key(), workspace.resolve("input.mp4"));
        verify(storageGateway).uploadZip(OUTPUT_BUCKET, "processed/usr-1/vid-1/frames.zip", zipPath);
        verify(metricsGateway).recordFfmpegDuration(any());
        verify(metricsGateway).recordSuccess(2);
        verify(workspaceManager).cleanup(workspace);

        ArgumentCaptor<VideoEvent> eventCaptor = ArgumentCaptor.forClass(VideoEvent.class);
        verify(eventPublisher, times(2)).publish(eventCaptor.capture());

        List<VideoEvent> published = eventCaptor.getAllValues();
        assertThat(published.get(0).eventType()).isEqualTo(VideoEventType.VIDEO_PROCESSING_STARTED);
        assertThat(published.get(0).status()).isEqualTo(VideoStatus.PROCESSING);
        assertThat(published.get(1).eventType()).isEqualTo(VideoEventType.VIDEO_PROCESSED);
        assertThat(published.get(1).status()).isEqualTo(VideoStatus.COMPLETED);
        assertThat(published.get(1).zipS3Key()).isEqualTo("processed/usr-1/vid-1/frames.zip");
        assertThat(published.get(1).frameCount()).isEqualTo(2);
    }

    @Test
    void shouldSkipProcessingWhenZipAlreadyExistsIdempotently() {
        VideoProcessingJob job = sampleJob(1, 3);
        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(true);

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_IDEMPOTENT);
        verify(metricsGateway).recordIdempotentSkip();
        verify(storageGateway, never()).downloadVideo(any(), any(), any());
        verify(frameExtractorGateway, never()).extractFrames(any(), any(), anyInt());
        verify(eventPublisher, never()).publish(any());
    }

    @Test
    void shouldPublishFailureAndAckWhenFormatIsUnsupported() {
        VideoProcessingJob job = new VideoProcessingJob(
                "evt-1", "corr-1", "vid-1", "usr-1", "user@fiap.com",
                "arquivo.txt", "bucket", "raw/usr-1/vid-1/arquivo.txt", 1, 1, 3
        );
        when(idGeneratorPort.generate()).thenReturn("evt-fail");
        when(clockPort.now()).thenReturn(FIXED_TIME);

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_PERMANENT_FAILURE);
        verify(metricsGateway).recordFailure("UNSUPPORTED_VIDEO_FORMAT", true);

        ArgumentCaptor<VideoEvent> eventCaptor = ArgumentCaptor.forClass(VideoEvent.class);
        verify(eventPublisher).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().eventType()).isEqualTo(VideoEventType.VIDEO_FAILED);
        assertThat(eventCaptor.getValue().errorCode()).isEqualTo("UNSUPPORTED_VIDEO_FORMAT");
    }

    @Test
    void shouldPublishFailureAndAckWhenNoFramesExtracted() {
        VideoProcessingJob job = sampleJob(1, 3);
        Path workspace = Path.of("/tmp/ws-empty");

        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(false);
        when(idGeneratorPort.generate()).thenReturn("evt-start", "evt-fail");
        when(clockPort.now()).thenReturn(FIXED_TIME);
        when(workspaceManager.createWorkspace(job.videoId())).thenReturn(workspace);
        when(frameExtractorGateway.extractFrames(any(), any(), eq(1))).thenReturn(List.of());

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_PERMANENT_FAILURE);
        verify(workspaceManager).cleanup(workspace);
        verify(archiveCompressorGateway, never()).compressToZip(anyList(), any());
        verify(metricsGateway).recordFailure("NO_FRAMES_EXTRACTED", true);
    }

    @Test
    void shouldPublishFailureAndAckOnPermanentFfmpegError() {
        VideoProcessingJob job = sampleJob(1, 3);
        Path workspace = Path.of("/tmp/ws-corrupt");

        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(false);
        when(idGeneratorPort.generate()).thenReturn("evt-start", "evt-fail");
        when(clockPort.now()).thenReturn(FIXED_TIME);
        when(workspaceManager.createWorkspace(job.videoId())).thenReturn(workspace);
        when(frameExtractorGateway.extractFrames(any(), any(), eq(1)))
                .thenThrow(new PermanentVideoProcessingException("FFMPEG_INVALID_VIDEO", "Video corrompido"));

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_PERMANENT_FAILURE);
        verify(workspaceManager).cleanup(workspace);
        verify(metricsGateway).recordFailure("FFMPEG_INVALID_VIDEO", true);

        ArgumentCaptor<VideoEvent> eventCaptor = ArgumentCaptor.forClass(VideoEvent.class);
        verify(eventPublisher, times(2)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues().get(1).eventType()).isEqualTo(VideoEventType.VIDEO_FAILED);
        assertThat(eventCaptor.getAllValues().get(1).errorCode()).isEqualTo("FFMPEG_INVALID_VIDEO");
    }

    @Test
    void shouldNackWithoutPublishingFailureOnTransientErrorBeforeFinalAttempt() {
        VideoProcessingJob job = sampleJob(1, 3);
        Path workspace = Path.of("/tmp/ws-transient");

        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(false);
        when(idGeneratorPort.generate()).thenReturn("evt-start");
        when(clockPort.now()).thenReturn(FIXED_TIME);
        when(workspaceManager.createWorkspace(job.videoId())).thenReturn(workspace);
        doThrow(new TransientVideoProcessingException("S3_DOWNLOAD_ERROR", "Timeout"))
                .when(storageGateway).downloadVideo(any(), any(), any());

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.NACK_FOR_RETRY);
        verify(workspaceManager).cleanup(workspace);
        verify(metricsGateway).recordFailure("S3_DOWNLOAD_ERROR", false);
        verify(eventPublisher, times(1)).publish(any()); // apenas video.processing.started
    }

    @Test
    void shouldPublishFailureAndNackOnTransientErrorInFinalAttempt() {
        VideoProcessingJob job = sampleJob(3, 3);
        Path workspace = Path.of("/tmp/ws-final");

        when(storageGateway.objectExists(OUTPUT_BUCKET, job.deterministicZipS3Key())).thenReturn(false);
        when(idGeneratorPort.generate()).thenReturn("evt-start", "evt-fail");
        when(clockPort.now()).thenReturn(FIXED_TIME);
        when(workspaceManager.createWorkspace(job.videoId())).thenReturn(workspace);
        doThrow(new TransientVideoProcessingException("S3_DOWNLOAD_ERROR", "Timeout"))
                .when(storageGateway).downloadVideo(any(), any(), any());

        ProcessOutcome outcome = useCase.execute(job);

        assertThat(outcome).isEqualTo(ProcessOutcome.NACK_FOR_RETRY);
        verify(workspaceManager).cleanup(workspace);

        ArgumentCaptor<VideoEvent> eventCaptor = ArgumentCaptor.forClass(VideoEvent.class);
        verify(eventPublisher, times(2)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues().get(1).eventType()).isEqualTo(VideoEventType.VIDEO_FAILED);
        assertThat(eventCaptor.getAllValues().get(1).errorCode()).isEqualTo("S3_DOWNLOAD_ERROR");
    }

    private VideoProcessingJob sampleJob(int receiveCount, int maxReceiveCount) {
        return new VideoProcessingJob(
                "evt-upload-1",
                "corr-1",
                "vid-1",
                "usr-1",
                "user@fiap.com.br",
                "apresentacao.mp4",
                "fiapx-videos-bucket",
                "raw/usr-1/vid-1/apresentacao.mp4",
                1,
                receiveCount,
                maxReceiveCount
        );
    }
}
