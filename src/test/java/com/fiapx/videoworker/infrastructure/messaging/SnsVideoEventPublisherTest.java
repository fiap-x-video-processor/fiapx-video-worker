package com.fiapx.videoworker.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiapx.videoworker.domain.model.VideoEvent;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SnsVideoEventPublisherTest {

    @Mock
    private SnsClient snsClient;

    @Test
    void shouldPublishEnvelopeWithEventTypeMessageAttribute() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        WorkerProperties props = new WorkerProperties(
                false, "q", "arn:aws:sns:us-east-1:000000000000:video-events-topic",
                "b", "/tmp", "ffmpeg", 60, 1, 1, 1, 1, 30, 3, 500
        );
        SnsVideoEventPublisher publisher = new SnsVideoEventPublisher(snsClient, mapper, props);

        VideoProcessingJob job = new VideoProcessingJob(
                "evt-1", "corr-123", "vid-1", "usr-1", "user@fiap.com.br",
                "video.mp4", "fiapx-videos-bucket", "raw/usr-1/vid-1/video.mp4", 1, 1, 3
        );
        VideoEvent event = VideoEvent.failed(
                "evt-fail", Instant.parse("2026-12-11T21:00:00Z"), job, "FFMPEG_INVALID_VIDEO", "Corrompido"
        );

        publisher.publish(event);

        ArgumentCaptor<PublishRequest> captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient).publish(captor.capture());

        PublishRequest request = captor.getValue();
        assertThat(request.topicArn()).isEqualTo("arn:aws:sns:us-east-1:000000000000:video-events-topic");
        assertThat(request.messageAttributes().get("eventType").stringValue()).isEqualTo("video.failed");
        assertThat(request.messageAttributes().get("correlationId").stringValue()).isEqualTo("corr-123");

        JsonNode json = mapper.readTree(request.message());
        assertThat(json.get("eventType").asText()).isEqualTo("video.failed");
        assertThat(json.get("payload").get("status").asText()).isEqualTo("FAILED");
        assertThat(json.get("payload").get("errorCode").asText()).isEqualTo("FFMPEG_INVALID_VIDEO");
    }
}
