package com.fiapx.videoworker.infrastructure.storage;

import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LocalWorkspaceManagerTest {

    @Test
    void shouldCreateIsolatedWorkspacesAndCleanupRecursively(@TempDir Path tempDir) throws Exception {
        WorkerProperties props = new WorkerProperties(
                false, "q", "t", "b", tempDir.toString(), "ffmpeg", 60, 1, 1, 1, 1, 30, 3, 500
        );
        LocalWorkspaceManager manager = new LocalWorkspaceManager(props);

        Path ws1 = manager.createWorkspace("vid-123");
        Path ws2 = manager.createWorkspace("vid-123");

        assertThat(ws1).exists().isNotEqualTo(ws2);
        assertThat(ws2).exists();

        Path nestedFile = ws1.resolve("frames/frame_0001.png");
        Files.createDirectories(nestedFile.getParent());
        Files.writeString(nestedFile, "data");

        manager.cleanup(ws1);
        manager.cleanup(ws2);

        assertThat(ws1).doesNotExist();
        assertThat(ws2).doesNotExist();
    }
}
