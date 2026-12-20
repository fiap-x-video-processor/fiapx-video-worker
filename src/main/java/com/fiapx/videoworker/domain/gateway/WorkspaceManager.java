package com.fiapx.videoworker.domain.gateway;

import java.nio.file.Path;

public interface WorkspaceManager {

    Path createWorkspace(String videoId);

    void cleanup(Path workspaceDirectory);
}
