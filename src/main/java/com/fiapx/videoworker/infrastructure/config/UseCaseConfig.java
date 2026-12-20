package com.fiapx.videoworker.infrastructure.config;

import com.fiapx.videoworker.application.port.ClockPort;
import com.fiapx.videoworker.application.port.IdGeneratorPort;
import com.fiapx.videoworker.application.usecase.ProcessVideoUseCase;
import com.fiapx.videoworker.application.usecase.ProcessVideoUseCaseImpl;
import com.fiapx.videoworker.domain.gateway.ArchiveCompressorGateway;
import com.fiapx.videoworker.domain.gateway.FrameExtractorGateway;
import com.fiapx.videoworker.domain.gateway.ProcessingMetricsGateway;
import com.fiapx.videoworker.domain.gateway.VideoEventPublisher;
import com.fiapx.videoworker.domain.gateway.VideoStorageGateway;
import com.fiapx.videoworker.domain.gateway.WorkspaceManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class UseCaseConfig {

    @Bean
    public ProcessVideoUseCase processVideoUseCase(
            VideoStorageGateway storageGateway,
            FrameExtractorGateway frameExtractorGateway,
            ArchiveCompressorGateway archiveCompressorGateway,
            VideoEventPublisher eventPublisher,
            WorkspaceManager workspaceManager,
            ProcessingMetricsGateway metricsGateway,
            ClockPort clockPort,
            IdGeneratorPort idGeneratorPort,
            WorkerProperties workerProperties
    ) {
        return new ProcessVideoUseCaseImpl(
                storageGateway,
                frameExtractorGateway,
                archiveCompressorGateway,
                eventPublisher,
                workspaceManager,
                metricsGateway,
                clockPort,
                idGeneratorPort,
                workerProperties.outputBucket()
        );
    }
}
