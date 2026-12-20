package com.fiapx.videoworker.infrastructure.config;

import com.fiapx.videoworker.application.usecase.ProcessVideoUseCase;
import com.fiapx.videoworker.domain.gateway.ArchiveCompressorGateway;
import com.fiapx.videoworker.domain.gateway.FrameExtractorGateway;
import com.fiapx.videoworker.domain.gateway.ProcessingMetricsGateway;
import com.fiapx.videoworker.domain.gateway.VideoEventPublisher;
import com.fiapx.videoworker.domain.gateway.VideoStorageGateway;
import com.fiapx.videoworker.domain.gateway.WorkspaceManager;
import com.fiapx.videoworker.infrastructure.system.SystemClockAdapter;
import com.fiapx.videoworker.infrastructure.system.UuidGeneratorAdapter;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class InfrastructureConfigAndSystemTest {

    @Test
    void shouldCreateAwsClientsForLocalStackAndDefaultAws() {
        AwsClientConfig config = new AwsClientConfig();

        AwsProperties localProps = new AwsProperties(
                "us-east-1", "http://localhost:4566", "test", "test", true
        );
        try (S3Client s3 = config.s3Client(localProps);
             SqsClient sqs = config.sqsClient(localProps);
             SnsClient sns = config.snsClient(localProps)) {
            assertThat(s3).isNotNull();
            assertThat(sqs).isNotNull();
            assertThat(sns).isNotNull();
        }

        AwsProperties awsProps = new AwsProperties("us-east-1", "", "", "", false);
        try (S3Client s3 = config.s3Client(awsProps);
             SqsClient sqs = config.sqsClient(awsProps);
             SnsClient sns = config.snsClient(awsProps)) {
            assertThat(s3).isNotNull();
            assertThat(sqs).isNotNull();
            assertThat(sns).isNotNull();
        }
    }

    @Test
    void shouldCreateProcessVideoUseCaseAndSystemAdapters() {
        SystemClockAdapter clock = new SystemClockAdapter();
        UuidGeneratorAdapter idGen = new UuidGeneratorAdapter();

        assertThat(clock.now()).isNotNull();
        assertThat(idGen.generate()).isNotBlank().isNotEqualTo(idGen.generate());

        WorkerProperties props = new WorkerProperties(
                false, "q", "t", "fiapx-videos-bucket", "/tmp", "ffmpeg", 60, 1, 1, 1, 1, 30, 3, 500
        );
        UseCaseConfig useCaseConfig = new UseCaseConfig();
        ProcessVideoUseCase useCase = useCaseConfig.processVideoUseCase(
                mock(VideoStorageGateway.class),
                mock(FrameExtractorGateway.class),
                mock(ArchiveCompressorGateway.class),
                mock(VideoEventPublisher.class),
                mock(WorkspaceManager.class),
                mock(ProcessingMetricsGateway.class),
                clock,
                idGen,
                props
        );

        assertThat(useCase).isNotNull();
    }
}
