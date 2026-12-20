package com.fiapx.videoworker.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.VideoEventPublisher;
import com.fiapx.videoworker.domain.model.VideoEvent;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

import java.util.Map;

@Component
public class SnsVideoEventPublisher implements VideoEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(SnsVideoEventPublisher.class);

    private final SnsClient snsClient;
    private final ObjectMapper objectMapper;
    private final String eventsTopicArn;

    public SnsVideoEventPublisher(
            SnsClient snsClient,
            ObjectMapper objectMapper,
            WorkerProperties properties
    ) {
        this.snsClient = snsClient;
        this.objectMapper = objectMapper;
        this.eventsTopicArn = properties.eventsTopicArn();
    }

    @Override
    public void publish(VideoEvent event) {
        try {
            VideoEventEnvelope envelope = VideoEventEnvelope.fromDomain(event);
            String json = objectMapper.writeValueAsString(envelope);

            Map<String, MessageAttributeValue> attributes = Map.of(
                    "eventType", MessageAttributeValue.builder()
                            .dataType("String")
                            .stringValue(event.eventType().value())
                            .build(),
                    "correlationId", MessageAttributeValue.builder()
                            .dataType("String")
                            .stringValue(event.correlationId())
                            .build()
            );

            snsClient.publish(PublishRequest.builder()
                    .topicArn(eventsTopicArn)
                    .message(json)
                    .messageAttributes(attributes)
                    .build());

            log.info("Evento {} publicado no SNS para videoId={} (status={})",
                    event.eventType().value(), event.videoId(), event.status());

        } catch (JsonProcessingException | SdkException ex) {
            throw new TransientVideoProcessingException(
                    "SNS_PUBLISH_ERROR",
                    "Erro ao publicar evento " + event.eventType().value() + " no SNS: " + ex.getMessage(),
                    ex
            );
        }
    }
}
