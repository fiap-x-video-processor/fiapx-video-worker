package com.fiapx.videoworker.infrastructure.ffmpeg;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.FrameExtractorGateway;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@Component
public class FfmpegFrameExtractorAdapter implements FrameExtractorGateway {

    private static final Logger log = LoggerFactory.getLogger(FfmpegFrameExtractorAdapter.class);
    private static final int MAX_OUTPUT_SNIPPET = 500;

    private final String ffmpegPath;
    private final long timeoutSeconds;

    public FfmpegFrameExtractorAdapter(WorkerProperties properties) {
        this.ffmpegPath = properties.ffmpegPath();
        this.timeoutSeconds = Math.max(10L, properties.ffmpegTimeoutSeconds());
    }

    @Override
    public List<Path> extractFrames(Path videoFile, Path outputDirectory, int fps) {
        try {
            Files.createDirectories(outputDirectory);
        } catch (IOException ex) {
            throw new TransientVideoProcessingException(
                    "FRAMES_DIR_ERROR",
                    "Erro ao criar diretorio de frames: " + ex.getMessage(),
                    ex
            );
        }

        Path framePattern = outputDirectory.resolve("frame_%04d.png");
        ProcessBuilder pb = new ProcessBuilder(
                ffmpegPath,
                "-nostdin",
                "-hide_banner",
                "-loglevel", "error",
                "-i", videoFile.toAbsolutePath().toString(),
                "-vf", "fps=" + Math.max(1, fps),
                "-y",
                framePattern.toAbsolutePath().toString()
        );
        pb.redirectErrorStream(true);

        Process process;
        try {
            process = pb.start();
        } catch (IOException ex) {
            throw new TransientVideoProcessingException(
                    "FFMPEG_EXECUTION_ERROR",
                    "Falha ao iniciar processo FFmpeg (" + ffmpegPath + "): " + ex.getMessage(),
                    ex
            );
        }

        CompletableFuture<String> outputFuture = CompletableFuture.supplyAsync(() -> readProcessOutput(process));

        try {
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new TransientVideoProcessingException(
                        "FFMPEG_TIMEOUT",
                        "Tempo limite excedido (" + timeoutSeconds + "s) durante a extracao de frames."
                );
            }

            int exitCode = process.exitValue();
            String output = outputFuture.get(5, TimeUnit.SECONDS);

            if (exitCode != 0) {
                log.warn("FFmpeg retornou codigo {} para arquivo {}. Saida: {}", exitCode, videoFile.getFileName(), output);
                throw new PermanentVideoProcessingException(
                        "FFMPEG_INVALID_VIDEO",
                        "Nao foi possivel decodificar o arquivo de video enviado."
                );
            }

            return listExtractedFrames(outputDirectory);

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new TransientVideoProcessingException(
                    "FFMPEG_INTERRUPTED",
                    "Processamento de video interrompido.",
                    ex
            );
        } catch (PermanentVideoProcessingException | TransientVideoProcessingException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new TransientVideoProcessingException(
                    "FFMPEG_EXECUTION_ERROR",
                    "Erro inesperado durante execucao do FFmpeg: " + ex.getMessage(),
                    ex
            );
        }
    }

    private String readProcessOutput(Process process) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (sb.length() < MAX_OUTPUT_SNIPPET) {
                    if (!sb.isEmpty()) {
                        sb.append('\n');
                    }
                    sb.append(line);
                }
            }
        } catch (IOException ignored) {
            // Stream pode ser fechado ao finalizar o processo
        }
        return sb.toString();
    }

    private List<Path> listExtractedFrames(Path outputDirectory) {
        try (Stream<Path> stream = Files.list(outputDirectory)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
        } catch (IOException ex) {
            throw new TransientVideoProcessingException(
                    "FRAMES_READ_ERROR",
                    "Erro ao listar frames extraidos: " + ex.getMessage(),
                    ex
            );
        }
    }
}
