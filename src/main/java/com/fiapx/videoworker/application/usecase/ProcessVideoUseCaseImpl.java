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
import com.fiapx.videoworker.domain.model.VideoFormat;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class ProcessVideoUseCaseImpl implements ProcessVideoUseCase {

    private final VideoStorageGateway storageGateway;
    private final FrameExtractorGateway frameExtractorGateway;
    private final ArchiveCompressorGateway archiveCompressorGateway;
    private final VideoEventPublisher eventPublisher;
    private final WorkspaceManager workspaceManager;
    private final ProcessingMetricsGateway metricsGateway;
    private final ClockPort clockPort;
    private final IdGeneratorPort idGeneratorPort;
    private final String outputBucket;

    public ProcessVideoUseCaseImpl(
            VideoStorageGateway storageGateway,
            FrameExtractorGateway frameExtractorGateway,
            ArchiveCompressorGateway archiveCompressorGateway,
            VideoEventPublisher eventPublisher,
            WorkspaceManager workspaceManager,
            ProcessingMetricsGateway metricsGateway,
            ClockPort clockPort,
            IdGeneratorPort idGeneratorPort,
            String outputBucket
    ) {
        this.storageGateway = Objects.requireNonNull(storageGateway, "storageGateway");
        this.frameExtractorGateway = Objects.requireNonNull(frameExtractorGateway, "frameExtractorGateway");
        this.archiveCompressorGateway = Objects.requireNonNull(archiveCompressorGateway, "archiveCompressorGateway");
        this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher");
        this.workspaceManager = Objects.requireNonNull(workspaceManager, "workspaceManager");
        this.metricsGateway = Objects.requireNonNull(metricsGateway, "metricsGateway");
        this.clockPort = Objects.requireNonNull(clockPort, "clockPort");
        this.idGeneratorPort = Objects.requireNonNull(idGeneratorPort, "idGeneratorPort");
        this.outputBucket = Objects.requireNonNull(outputBucket, "outputBucket");
    }

    @Override
    public ProcessOutcome execute(VideoProcessingJob job) {
        Objects.requireNonNull(job, "job");
        String zipS3Key = job.deterministicZipS3Key();
        Path workspace = null;

        try {
            validateSupportedFormat(job);

            if (storageGateway.objectExists(outputBucket, zipS3Key)) {
                metricsGateway.recordIdempotentSkip();
                return ProcessOutcome.ACK_IDEMPOTENT;
            }

            eventPublisher.publish(VideoEvent.processingStarted(
                    idGeneratorPort.generate(),
                    clockPort.now(),
                    job
            ));

            workspace = workspaceManager.createWorkspace(job.videoId());
            Path rawVideoFile = workspace.resolve("input" + job.resolvedExtension());
            Path framesDir = workspace.resolve("frames");
            Path zipOutputPath = workspace.resolve("frames.zip");

            storageGateway.downloadVideo(job.rawS3Bucket(), job.rawS3Key(), rawVideoFile);

            Instant extractionStart = clockPort.now();
            List<Path> extractedFrames = frameExtractorGateway.extractFrames(rawVideoFile, framesDir, job.fps());
            Duration extractionDuration = Duration.between(extractionStart, clockPort.now());
            metricsGateway.recordFfmpegDuration(extractionDuration.isNegative() ? Duration.ZERO : extractionDuration);

            if (extractedFrames == null || extractedFrames.isEmpty()) {
                throw new PermanentVideoProcessingException(
                        "NO_FRAMES_EXTRACTED",
                        "Nenhum frame foi extraido do video enviado."
                );
            }

            Path zipFile = archiveCompressorGateway.compressToZip(extractedFrames, zipOutputPath);
            storageGateway.uploadZip(outputBucket, zipS3Key, zipFile);

            eventPublisher.publish(VideoEvent.processed(
                    idGeneratorPort.generate(),
                    clockPort.now(),
                    job,
                    zipS3Key,
                    extractedFrames.size()
            ));

            metricsGateway.recordSuccess(extractedFrames.size());
            return ProcessOutcome.ACK_SUCCESS;

        } catch (PermanentVideoProcessingException ex) {
            metricsGateway.recordFailure(ex.getErrorCode(), true);
            publishFailureEvent(job, ex.getErrorCode(), ex.getMessage());
            return ProcessOutcome.ACK_PERMANENT_FAILURE;

        } catch (TransientVideoProcessingException ex) {
            metricsGateway.recordFailure(ex.getErrorCode(), false);
            if (job.isFinalAttempt()) {
                publishFailureEvent(job, ex.getErrorCode(), ex.getMessage());
            }
            return ProcessOutcome.NACK_FOR_RETRY;

        } catch (RuntimeException ex) {
            String errorCode = "UNEXPECTED_PROCESSING_ERROR";
            metricsGateway.recordFailure(errorCode, false);
            if (job.isFinalAttempt()) {
                publishFailureEvent(job, errorCode, "Erro inesperado ao processar o video: " + ex.getMessage());
            }
            return ProcessOutcome.NACK_FOR_RETRY;

        } finally {
            if (workspace != null) {
                workspaceManager.cleanup(workspace);
            }
        }
    }

    private void validateSupportedFormat(VideoProcessingJob job) {
        if (!VideoFormat.isSupported(job.originalFilename()) && !VideoFormat.isSupported(job.rawS3Key())) {
            throw new PermanentVideoProcessingException(
                    "UNSUPPORTED_VIDEO_FORMAT",
                    "Formato de arquivo nao suportado: " + job.originalFilename()
                            + ". Formatos aceitos: " + VideoFormat.supportedExtensions()
            );
        }
    }

    private void publishFailureEvent(VideoProcessingJob job, String errorCode, String errorMessage) {
        eventPublisher.publish(VideoEvent.failed(
                idGeneratorPort.generate(),
                clockPort.now(),
                job,
                errorCode,
                errorMessage
        ));
    }
}
