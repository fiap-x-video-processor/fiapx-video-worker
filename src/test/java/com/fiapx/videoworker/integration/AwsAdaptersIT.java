package com.fiapx.videoworker.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiapx.videoworker.domain.model.VideoEvent;
import com.fiapx.videoworker.domain.model.VideoProcessingJob;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import com.fiapx.videoworker.infrastructure.messaging.SnsVideoEventPublisher;
import com.fiapx.videoworker.infrastructure.storage.S3VideoStorageAdapter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.CreateTopicRequest;
import software.amazon.awssdk.services.sns.model.SubscribeRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.CreateQueueRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testcontainers.containers.localstack.LocalStackContainer.Service.S3;
import static org.testcontainers.containers.localstack.LocalStackContainer.Service.SNS;
import static org.testcontainers.containers.localstack.LocalStackContainer.Service.SQS;

@Testcontainers
class AwsAdaptersIT {

    @Container
    static LocalStackContainer localstack = new LocalStackContainer(
            DockerImageName.parse("localstack/localstack:3.8")
    ).withServices(S3, SQS, SNS);

    private static S3Client s3Client;
    private static SqsClient sqsClient;
    private static SnsClient snsClient;
    private static String topicArn;
    private static String statusQueueUrl;
    private static String notifQueueUrl;

    @BeforeAll
    static void setUpAws() {
        StaticCredentialsProvider creds = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(localstack.getAccessKey(), localstack.getSecretKey())
        );
        Region region = Region.of(localstack.getRegion());

        s3Client = S3Client.builder()
                .endpointOverride(localstack.getEndpointOverride(S3))
                .region(region)
                .credentialsProvider(creds)
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();

        sqsClient = SqsClient.builder()
                .endpointOverride(localstack.getEndpointOverride(SQS))
                .region(region)
                .credentialsProvider(creds)
                .build();

        snsClient = SnsClient.builder()
                .endpointOverride(localstack.getEndpointOverride(SNS))
                .region(region)
                .credentialsProvider(creds)
                .build();

        s3Client.createBucket(CreateBucketRequest.builder().bucket("fiapx-videos-bucket").build());
        topicArn = snsClient.createTopic(CreateTopicRequest.builder().name("video-events-topic").build()).topicArn();

        statusQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName("video-status-updates-queue").build()).queueUrl();
        notifQueueUrl = sqsClient.createQueue(CreateQueueRequest.builder().queueName("video-notifications-queue").build()).queueUrl();

        String statusQueueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                .queueUrl(statusQueueUrl).attributeNames(QueueAttributeName.QUEUE_ARN).build()).attributes().get(QueueAttributeName.QUEUE_ARN);
        String notifQueueArn = sqsClient.getQueueAttributes(GetQueueAttributesRequest.builder()
                .queueUrl(notifQueueUrl).attributeNames(QueueAttributeName.QUEUE_ARN).build()).attributes().get(QueueAttributeName.QUEUE_ARN);

        snsClient.subscribe(SubscribeRequest.builder().topicArn(topicArn).protocol("sqs").endpoint(statusQueueArn).build());
        snsClient.subscribe(SubscribeRequest.builder()
                .topicArn(topicArn)
                .protocol("sqs")
                .endpoint(notifQueueArn)
                .attributes(Map.of("FilterPolicy", "{\"eventType\":[\"video.failed\"]}"))
                .build());
    }

    @Test
    void shouldUploadAndDownloadZipInS3AndFanOutEventsInSns(@TempDir Path tempDir) throws Exception {
        S3VideoStorageAdapter s3Adapter = new S3VideoStorageAdapter(s3Client);
        Path sampleZip = tempDir.resolve("frames.zip");
        Files.writeString(sampleZip, "zip-content");

        assertThat(s3Adapter.objectExists("fiapx-videos-bucket", "processed/u1/v1/frames.zip")).isFalse();
        s3Adapter.uploadZip("fiapx-videos-bucket", "processed/u1/v1/frames.zip", sampleZip);
        assertThat(s3Adapter.objectExists("fiapx-videos-bucket", "processed/u1/v1/frames.zip")).isTrue();

        Path downloaded = tempDir.resolve("downloaded.zip");
        s3Adapter.downloadVideo("fiapx-videos-bucket", "processed/u1/v1/frames.zip", downloaded);
        assertThat(Files.readString(downloaded)).isEqualTo("zip-content");

        WorkerProperties props = new WorkerProperties(
                false, "q", topicArn, "fiapx-videos-bucket", tempDir.toString(), "ffmpeg", 60, 1, 1, 1, 1, 30, 3, 500
        );
        SnsVideoEventPublisher publisher = new SnsVideoEventPublisher(snsClient, new ObjectMapper(), props);
        VideoProcessingJob job = new VideoProcessingJob(
                "e1", "corr-1", "v1", "u1", "user@fiap.com.br", "demo.mp4",
                "fiapx-videos-bucket", "raw/u1/v1/demo.mp4", 1, 1, 3
        );

        publisher.publish(VideoEvent.processed("e2", Instant.now(), job, "processed/u1/v1/frames.zip", 5));
        publisher.publish(VideoEvent.failed("e3", Instant.now(), job, "FFMPEG_INVALID_VIDEO", "erro"));

        var statusMessages = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(statusQueueUrl).maxNumberOfMessages(10).waitTimeSeconds(2).build()).messages();
        var notifMessages = sqsClient.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(notifQueueUrl).maxNumberOfMessages(10).waitTimeSeconds(2).build()).messages();

        assertThat(statusMessages).hasSize(2);
        assertThat(notifMessages).hasSize(1);
        assertThat(notifMessages.getFirst().body()).contains("video.failed");
    }
}
