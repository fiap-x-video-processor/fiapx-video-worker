package com.fiapx.videoworker.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.SnsClientBuilder;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.SqsClientBuilder;

import java.net.URI;

@Configuration
public class AwsClientConfig {

    @Bean
    public S3Client s3Client(AwsProperties props) {
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(credentialsProvider(props))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(props.s3PathStyleAccess())
                        .build());

        if (hasEndpoint(props)) {
            builder.endpointOverride(URI.create(props.endpointUrl()));
        }
        return builder.build();
    }

    @Bean
    public SqsClient sqsClient(AwsProperties props) {
        SqsClientBuilder builder = SqsClient.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(credentialsProvider(props));

        if (hasEndpoint(props)) {
            builder.endpointOverride(URI.create(props.endpointUrl()));
        }
        return builder.build();
    }

    @Bean
    public SnsClient snsClient(AwsProperties props) {
        SnsClientBuilder builder = SnsClient.builder()
                .region(Region.of(props.region()))
                .credentialsProvider(credentialsProvider(props));

        if (hasEndpoint(props)) {
            builder.endpointOverride(URI.create(props.endpointUrl()));
        }
        return builder.build();
    }

    private AwsCredentialsProvider credentialsProvider(AwsProperties props) {
        if (props.accessKey() != null && !props.accessKey().isBlank()
                && props.secretKey() != null && !props.secretKey().isBlank()) {
            return StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(props.accessKey(), props.secretKey())
            );
        }
        return DefaultCredentialsProvider.create();
    }

    private boolean hasEndpoint(AwsProperties props) {
        return props.endpointUrl() != null && !props.endpointUrl().isBlank();
    }
}
