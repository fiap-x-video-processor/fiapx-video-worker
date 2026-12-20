package com.fiapx.videoworker.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "fiapx.aws")
public record AwsProperties(
        String region,
        String endpointUrl,
        String accessKey,
        String secretKey,
        boolean s3PathStyleAccess
) {
}
