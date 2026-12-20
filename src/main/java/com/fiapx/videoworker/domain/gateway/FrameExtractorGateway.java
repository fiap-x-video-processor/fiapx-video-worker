package com.fiapx.videoworker.domain.gateway;

import java.nio.file.Path;
import java.util.List;

public interface FrameExtractorGateway {

    List<Path> extractFrames(Path videoFile, Path outputDirectory, int fps);
}
