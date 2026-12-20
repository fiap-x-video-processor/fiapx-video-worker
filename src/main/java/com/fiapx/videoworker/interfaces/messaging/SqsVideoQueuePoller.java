package com.fiapx.videoworker.interfaces.messaging;

import com.fiapx.videoworker.application.usecase.ProcessOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class SqsVideoQueuePoller implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(SqsVideoQueuePoller.class);

    private final SqsClient sqsClient;
    private final SqsVideoMessageProcessor messageProcessor;
    private final boolean enabled;
    private final String processingQueueUrl;
    private final int concurrency;
    private final int maxMessagesPerPoll;
    private final int waitTimeSeconds;
    private final int visibilityTimeoutSeconds;
    private final int maxReceiveCount;
    private final long pollErrorBackoffMs;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executorService;

    public SqsVideoQueuePoller(
            SqsClient sqsClient,
            SqsVideoMessageProcessor messageProcessor,
            @Value("${fiapx.worker.enabled:true}") boolean enabled,
            @Value("${fiapx.worker.processing-queue-url}") String processingQueueUrl,
            @Value("${fiapx.worker.concurrency:2}") int concurrency,
            @Value("${fiapx.worker.max-messages-per-poll:5}") int maxMessagesPerPoll,
            @Value("${fiapx.worker.wait-time-seconds:20}") int waitTimeSeconds,
            @Value("${fiapx.worker.visibility-timeout-seconds:300}") int visibilityTimeoutSeconds,
            @Value("${fiapx.worker.max-receive-count:3}") int maxReceiveCount,
            @Value("${fiapx.worker.poll-error-backoff-ms:3000}") long pollErrorBackoffMs
    ) {
        this.sqsClient = sqsClient;
        this.messageProcessor = messageProcessor;
        this.enabled = enabled;
        this.processingQueueUrl = processingQueueUrl;
        this.concurrency = concurrency;
        this.maxMessagesPerPoll = maxMessagesPerPoll;
        this.waitTimeSeconds = waitTimeSeconds;
        this.visibilityTimeoutSeconds = visibilityTimeoutSeconds;
        this.maxReceiveCount = maxReceiveCount;
        this.pollErrorBackoffMs = pollErrorBackoffMs;
    }

    @Override
    public void start() {
        if (!enabled) {
            log.info("Poller SQS desabilitado via configuracao (fiapx.worker.enabled=false).");
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }

        int workers = Math.max(1, concurrency);
        this.executorService = Executors.newFixedThreadPool(workers, r -> {
            Thread thread = new Thread(r);
            thread.setName("fiapx-sqs-worker-" + thread.threadId());
            thread.setDaemon(false);
            return thread;
        });

        log.info("Iniciando {} workers concorrentes consumindo fila SQS: {}", workers, processingQueueUrl);
        for (int i = 0; i < workers; i++) {
            executorService.submit(this::pollLoop);
        }
    }

    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        log.info("Encerrando poller SQS (graceful shutdown)...");
        if (executorService != null) {
            executorService.shutdown();
            try {
                if (!executorService.awaitTermination(45, TimeUnit.SECONDS)) {
                    log.warn("Timeout aguardando encerramento dos workers; forcando shutdownNow.");
                    executorService.shutdownNow();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                executorService.shutdownNow();
            }
        }
        log.info("Poller SQS encerrado.");
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    private void pollLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                ReceiveMessageRequest request = ReceiveMessageRequest.builder()
                        .queueUrl(processingQueueUrl)
                        .maxNumberOfMessages(Math.min(10, Math.max(1, maxMessagesPerPoll)))
                        .waitTimeSeconds(waitTimeSeconds)
                        .visibilityTimeout(visibilityTimeoutSeconds)
                        .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                        .build();

                ReceiveMessageResponse response = sqsClient.receiveMessage(request);
                List<Message> messages = response.messages();
                if (messages == null || messages.isEmpty()) {
                    continue;
                }

                for (Message message : messages) {
                    if (!running.get()) {
                        break;
                    }
                    handleSingleMessage(message);
                }
            } catch (Exception ex) {
                if (!running.get()) {
                    break;
                }
                log.error("Erro ao consultar fila SQS {}: {}", processingQueueUrl, ex.getMessage());
                sleepBackoff();
            }
        }
    }

    void handleSingleMessage(Message message) {
        int receiveCount = parseReceiveCount(message);
        ProcessOutcome outcome = messageProcessor.processRawMessage(message.messageId(), message.body(), receiveCount);
        if (outcome.shouldAck()) {
            acknowledge(message);
        } else {
            log.warn("Mensagem SQS {} mantida na fila para retry (receiveCount={}/{}).",
                    message.messageId(), receiveCount, maxReceiveCount);
        }
    }

    private void acknowledge(Message message) {
        try {
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(processingQueueUrl)
                    .receiptHandle(message.receiptHandle())
                    .build());
        } catch (Exception ex) {
            log.error("Falha ao enviar ACK (deleteMessage) da mensagem {}: {}", message.messageId(), ex.getMessage());
        }
    }

    private int parseReceiveCount(Message message) {
        if (message.attributes() == null) {
            return 1;
        }
        String raw = message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
        if (raw == null || raw.isBlank()) {
            return 1;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private void sleepBackoff() {
        try {
            Thread.sleep(Math.max(500L, pollErrorBackoffMs));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
