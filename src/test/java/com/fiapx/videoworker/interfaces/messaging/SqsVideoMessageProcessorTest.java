package com.fiapx.videoworker.interfaces.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiapx.videoworker.application.usecase.ProcessOutcome;
import com.fiapx.videoworker.application.usecase.ProcessVideoUseCase;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SqsVideoMessageProcessorTest {

    @Mock
    private ProcessVideoUseCase useCase;

    private SqsVideoMessageProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new SqsVideoMessageProcessor(new ObjectMapper(), useCase, 1, 3);
    }

    @Test
    void shouldParseDirectSqsMessageAndDelegateToUseCase() {
        String json = """
                {
                  "eventId": "evt-1",
                  "eventType": "video.uploaded",
                  "version": "1.0",
                  "correlationId": "corr-abc",
                  "timestamp": "2026-12-11T21:00:00Z",
                  "payload": {
                    "videoId": "vid-1",
                    "userId": "usr-1",
                    "userEmail": "user@fiap.com.br",
                    "originalFilename": "demo.mp4",
                    "rawS3Bucket": "fiapx-videos-bucket",
                    "rawS3Key": "raw/usr-1/vid-1/demo.mp4",
                    "fps": 2
                  }
                }
                """;

        when(useCase.execute(any())).thenReturn(ProcessOutcome.ACK_SUCCESS);

        ProcessOutcome outcome = processor.processRawMessage("msg-1", json, 2);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_SUCCESS);
        ArgumentCaptor<VideoProcessingJob> captor = ArgumentCaptor.forClass(VideoProcessingJob.class);
        verify(useCase).execute(captor.capture());

        VideoProcessingJob job = captor.getValue();
        assertThat(job.videoId()).isEqualTo("vid-1");
        assertThat(job.userId()).isEqualTo("usr-1");
        assertThat(job.fps()).isEqualTo(2);
        assertThat(job.receiveCount()).isEqualTo(2);
        assertThat(job.maxReceiveCount()).isEqualTo(3);
    }

    @Test
    void shouldUnwrapSnsEnvelopeMessage() {
        String inner = "{\\\"eventId\\\":\\\"evt-2\\\",\\\"correlationId\\\":\\\"corr-2\\\",\\\"payload\\\":{\\\"videoId\\\":\\\"vid-2\\\",\\\"userId\\\":\\\"usr-2\\\",\\\"userEmail\\\":\\\"a@b.com\\\",\\\"originalFilename\\\":\\\"a.mp4\\\",\\\"rawS3Bucket\\\":\\\"bkt\\\",\\\"rawS3Key\\\":\\\"raw/a.mp4\\\"}}";
        String snsEnvelope = "{\"Type\":\"Notification\",\"TopicArn\":\"arn:aws:sns:us-east-1:000000000000:topic\",\"Message\":\"" + inner + "\"}";

        when(useCase.execute(any())).thenReturn(ProcessOutcome.ACK_SUCCESS);

        ProcessOutcome outcome = processor.processRawMessage("msg-2", snsEnvelope, 1);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_SUCCESS);
        verify(useCase).execute(any(VideoProcessingJob.class));
    }

    @Test
    void shouldAckPermanentFailureWhenJsonIsMalformed() {
        ProcessOutcome outcome = processor.processRawMessage("msg-bad", "{invalid-json", 1);

        assertThat(outcome).isEqualTo(ProcessOutcome.ACK_PERMANENT_FAILURE);
        verifyNoInteractions(useCase);
    }
}
