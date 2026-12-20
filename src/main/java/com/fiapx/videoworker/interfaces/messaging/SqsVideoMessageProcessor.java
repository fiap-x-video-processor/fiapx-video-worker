package com.fiapx.videoworker.interfaces.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiapx.videoworker.application.usecase.ProcessOutcome;
import com.fiapx.videoworker.application.usecase.ProcessVideoUseCase;
import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SqsVideoMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(SqsVideoMessageProcessor.class);

    private final ObjectMapper objectMapper;
    private final ProcessVideoUseCase processVideoUseCase;
    private final int defaultFps;
    private final int maxReceiveCount;

    public SqsVideoMessageProcessor(
            ObjectMapper objectMapper,
            ProcessVideoUseCase processVideoUseCase,
            @Value("${fiapx.worker.default-fps:1}") int defaultFps,
            @Value("${fiapx.worker.max-receive-count:3}") int maxReceiveCount
    ) {
        this.objectMapper = objectMapper;
        this.processVideoUseCase = processVideoUseCase;
        this.defaultFps = defaultFps;
        this.maxReceiveCount = maxReceiveCount;
    }

    public ProcessOutcome processRawMessage(String messageId, String body, int receiveCount) {
        try {
            VideoUploadedMessage message = parseMessage(body);
            if (message == null || message.payload() == null) {
                log.error("Mensagem SQS {} descartada por payload ausente ou nulo.", messageId);
                return ProcessOutcome.ACK_PERMANENT_FAILURE;
            }

            VideoUploadedMessage.Payload payload = message.payload();
            int fps = (payload.fps() != null && payload.fps() > 0) ? payload.fps() : defaultFps;

            VideoProcessingJob job = new VideoProcessingJob(
                    message.eventId(),
                    message.correlationId(),
                    payload.videoId(),
                    payload.userId(),
                    payload.userEmail(),
                    payload.originalFilename(),
                    payload.rawS3Bucket(),
                    payload.rawS3Key(),
                    fps,
                    receiveCount,
                    maxReceiveCount
            );

            MDC.put("correlationId", job.correlationId());
            MDC.put("videoId", job.videoId());
            MDC.put("userId", job.userId());

            log.info("Iniciando processamento do job SQS messageId={}, receiveCount={}/{}, key={}",
                    messageId, receiveCount, maxReceiveCount, job.rawS3Key());

            ProcessOutcome outcome = processVideoUseCase.execute(job);
            log.info("Finalizado processamento do job SQS messageId={} com resultado={}", messageId, outcome);
            return outcome;

        } catch (PermanentVideoProcessingException ex) {
            log.error("Erro permanente de contrato na mensagem SQS {}: [{}] {}", messageId, ex.getErrorCode(), ex.getMessage());
            return ProcessOutcome.ACK_PERMANENT_FAILURE;
        } catch (JsonProcessingException ex) {
            log.error("JSON invalido recebido na mensagem SQS {}: {}", messageId, ex.getMessage());
            return ProcessOutcome.ACK_PERMANENT_FAILURE;
        } finally {
            MDC.clear();
        }
    }

    private VideoUploadedMessage parseMessage(String body) throws JsonProcessingException {
        JsonNode root = objectMapper.readTree(body);
        if (root != null && root.has("Message") && root.has("TopicArn")) {
            String unwrapped = root.get("Message").asText();
            return objectMapper.readValue(unwrapped, VideoUploadedMessage.class);
        }
        return objectMapper.treeToValue(root, VideoUploadedMessage.class);
    }
}
