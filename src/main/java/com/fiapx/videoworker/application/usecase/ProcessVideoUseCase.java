package com.fiapx.videoworker.application.usecase;

import com.fiapx.videoworker.domain.model.VideoProcessingJob;

public interface ProcessVideoUseCase {

    ProcessOutcome execute(VideoProcessingJob job);
}
