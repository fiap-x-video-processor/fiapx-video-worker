package com.fiapx.videoworker.interfaces.messaging;

import com.fiapx.videoworker.application.usecase.ProcessOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SqsVideoQueuePollerTest {

    @Mock
    private SqsClient sqsClient;
    @Mock
    private SqsVideoMessageProcessor messageProcessor;

    private static final String QUEUE_URL = "http://localhost:4566/000000000000/video-processing-queue";
    private SqsVideoQueuePoller poller;

    @BeforeEach
    void setUp() {
        poller = new SqsVideoQueuePoller(
                sqsClient,
                messageProcessor,
                false,
                QUEUE_URL,
                1,
                1,
                1,
                30,
                3,
                500
        );
    }

    @Test
    void shouldAcknowledgeMessageWhenOutcomeShouldAck() {
        Message message = Message.builder()
                .messageId("m-1")
                .receiptHandle("rh-1")
                .body("{}")
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "1"))
                .build();

        when(messageProcessor.processRawMessage("m-1", "{}", 1)).thenReturn(ProcessOutcome.ACK_SUCCESS);

        poller.handleSingleMessage(message);

        verify(sqsClient).deleteMessage(DeleteMessageRequest.builder()
                .queueUrl(QUEUE_URL)
                .receiptHandle("rh-1")
                .build());
    }

    @Test
    void shouldNotDeleteMessageWhenOutcomeIsNackForRetry() {
        Message message = Message.builder()
                .messageId("m-2")
                .receiptHandle("rh-2")
                .body("{}")
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "2"))
                .build();

        when(messageProcessor.processRawMessage("m-2", "{}", 2)).thenReturn(ProcessOutcome.NACK_FOR_RETRY);

        poller.handleSingleMessage(message);

        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void shouldNotStartWhenDisabled() {
        poller.start();
        assertThat(poller.isRunning()).isFalse();
        poller.stop();
    }

    @Test
    void shouldPollAndProcessMessagesWhenEnabledAndStopGracefully() throws Exception {
        SqsVideoQueuePoller activePoller = new SqsVideoQueuePoller(
                sqsClient, messageProcessor, true, QUEUE_URL, 1, 1, 1, 30, 3, 500
        );

        Message msg = Message.builder()
                .messageId("m-live")
                .receiptHandle("rh-live")
                .body("{}")
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "1"))
                .build();

        CountDownLatch processedLatch = new CountDownLatch(1);
        when(sqsClient.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(msg).build())
                .thenReturn(ReceiveMessageResponse.builder().build());
        when(messageProcessor.processRawMessage("m-live", "{}", 1)).thenAnswer(inv -> {
            processedLatch.countDown();
            return ProcessOutcome.ACK_SUCCESS;
        });

        activePoller.start();
        try {
            assertThat(activePoller.isRunning()).isTrue();
            assertThat(processedLatch.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            activePoller.stop();
        }

        assertThat(activePoller.isRunning()).isFalse();
        verify(sqsClient, atLeastOnce()).deleteMessage(any(DeleteMessageRequest.class));
    }
}
