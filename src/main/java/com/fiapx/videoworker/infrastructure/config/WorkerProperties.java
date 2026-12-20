package com.fiapx.videoworker.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "fiapx.worker")
public record WorkerProperties(
        boolean enabled,
        String processingQueueUrl,
        String eventsTopicArn,
        String outputBucket,
        String workDir,
        String ffmpegPath,
        long ffmpegTimeoutSeconds,
        int defaultFps,
        int concurrency,
        int maxMessagesPerPoll,
        int waitTimeSeconds,
        int visibilityTimeoutSeconds,
        int maxReceiveCount,
        long pollErrorBackoffMs
) {
}
