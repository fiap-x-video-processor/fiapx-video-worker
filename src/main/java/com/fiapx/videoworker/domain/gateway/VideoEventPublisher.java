package com.fiapx.videoworker.domain.gateway;

import com.fiapx.videoworker.domain.model.VideoEvent;

public interface VideoEventPublisher {

    void publish(VideoEvent event);
}
