package com.fiapx.videoworker.infrastructure.storage;

import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.WorkspaceManager;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

@Component
public class LocalWorkspaceManager implements WorkspaceManager {

    private static final Logger log = LoggerFactory.getLogger(LocalWorkspaceManager.class);

    private final Path baseWorkDir;

    public LocalWorkspaceManager(WorkerProperties properties) {
        this.baseWorkDir = Path.of(properties.workDir()).toAbsolutePath().normalize();
    }

    @Override
    public Path createWorkspace(String videoId) {
        try {
            Files.createDirectories(baseWorkDir);
            String sanitizedId = videoId.replaceAll("[^a-zA-Z0-9_-]", "_");
            String folderName = sanitizedId + "_" + UUID.randomUUID();
            Path workspace = baseWorkDir.resolve(folderName).normalize();
            if (!workspace.startsWith(baseWorkDir)) {
                throw new TransientVideoProcessingException("WORKSPACE_PATH_ERROR", "Caminho de workspace invalido.");
            }
            return Files.createDirectories(workspace);
        } catch (IOException ex) {
            throw new TransientVideoProcessingException(
                    "WORKSPACE_CREATION_ERROR",
                    "Nao foi possivel criar diretorio temporario de processamento: " + ex.getMessage(),
                    ex
            );
        }
    }

    @Override
    public void cleanup(Path workspaceDirectory) {
        if (workspaceDirectory == null || !Files.exists(workspaceDirectory)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(workspaceDirectory)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    log.warn("Nao foi possivel remover arquivo temporario {}: {}", path, ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Falha ao percorrer workspace {} para limpeza: {}", workspaceDirectory, ex.getMessage());
        }
    }
}
