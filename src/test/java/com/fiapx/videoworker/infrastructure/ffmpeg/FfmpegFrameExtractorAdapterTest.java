package com.fiapx.videoworker.infrastructure.ffmpeg;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.infrastructure.config.WorkerProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FfmpegFrameExtractorAdapterTest {

    @Test
    void shouldThrowTransientExceptionWhenFfmpegBinaryDoesNotExist(@TempDir Path tempDir) throws Exception {
        WorkerProperties props = new WorkerProperties(
                false, "q", "t", "b", tempDir.toString(),
                "nonexistent-ffmpeg-binary-xyz", 15, 1, 1, 1, 1, 30, 3, 500
        );
        FfmpegFrameExtractorAdapter adapter = new FfmpegFrameExtractorAdapter(props);
        Path fakeVideo = tempDir.resolve("video.mp4");
        Files.writeString(fakeVideo, "data");

        assertThatThrownBy(() -> adapter.extractFrames(fakeVideo, tempDir.resolve("frames"), 1))
                .isInstanceOf(TransientVideoProcessingException.class)
                .hasMessageContaining("Falha ao iniciar processo FFmpeg");
    }

    @Test
    void shouldThrowPermanentExceptionWhenProcessExitsWithNonZeroCode(@TempDir Path tempDir) throws Exception {
        String failingCommand = isWindows() ? "cmd" : "sh";
        WorkerProperties props = new WorkerProperties(
                false, "q", "t", "b", tempDir.toString(),
                failingCommand, 15, 1, 1, 1, 1, 30, 3, 500
        );
        FfmpegFrameExtractorAdapter adapter = new FfmpegFrameExtractorAdapter(props);
        Path fakeVideo = tempDir.resolve("corrupt.mp4");
        Files.writeString(fakeVideo, "not-a-video");

        // cmd / sh com flags do ffmpeg (-nostdin ...) encerra com exit code != 0
        // No Windows, cmd ignora flags desconhecidas e entra em modo interativo; vamos usar um script real em @TempDir
        Path failScript = createScript(tempDir, "fake-ffmpeg-fail", 1, null);
        WorkerProperties scriptProps = new WorkerProperties(
                false, "q", "t", "b", tempDir.toString(),
                failScript.toString(), 15, 1, 1, 1, 1, 30, 3, 500
        );
        FfmpegFrameExtractorAdapter scriptAdapter = new FfmpegFrameExtractorAdapter(scriptProps);

        assertThatThrownBy(() -> scriptAdapter.extractFrames(fakeVideo, tempDir.resolve("frames"), 1))
                .isInstanceOf(PermanentVideoProcessingException.class)
                .hasMessageContaining("Nao foi possivel decodificar");
    }

    @Test
    void shouldReturnSortedPngFramesWhenProcessSucceeds(@TempDir Path tempDir) throws Exception {
        Path framesDir = tempDir.resolve("frames");
        Path okScript = createScript(tempDir, "fake-ffmpeg-ok", 0, framesDir);

        WorkerProperties props = new WorkerProperties(
                false, "q", "t", "b", tempDir.toString(),
                okScript.toString(), 15, 1, 1, 1, 1, 30, 3, 500
        );
        FfmpegFrameExtractorAdapter adapter = new FfmpegFrameExtractorAdapter(props);
        Path fakeVideo = tempDir.resolve("valid.mp4");
        Files.writeString(fakeVideo, "valid");

        List<Path> frames = adapter.extractFrames(fakeVideo, framesDir, 1);

        assertThat(frames)
                .extracting(p -> p.getFileName().toString())
                .containsExactly("frame_0001.png", "frame_0002.png");
    }

    private Path createScript(Path tempDir, String name, int exitCode, Path framesDir) throws Exception {
        if (isWindows()) {
            Path bat = tempDir.resolve(name + ".bat");
            StringBuilder sb = new StringBuilder("@echo off\r\n");
            if (framesDir != null) {
                sb.append("echo png2 > \"").append(framesDir.resolve("frame_0002.png")).append("\"\r\n");
                sb.append("echo png1 > \"").append(framesDir.resolve("frame_0001.png")).append("\"\r\n");
                sb.append("echo ignore > \"").append(framesDir.resolve("readme.txt")).append("\"\r\n");
            } else {
                sb.append("echo Invalid data found when processing input 1>&2\r\n");
            }
            sb.append("exit /b ").append(exitCode).append("\r\n");
            Files.writeString(bat, sb.toString());
            return bat;
        } else {
            Path sh = tempDir.resolve(name + ".sh");
            StringBuilder sb = new StringBuilder("#!/bin/sh\n");
            if (framesDir != null) {
                sb.append("echo png2 > \"").append(framesDir.resolve("frame_0002.png")).append("\"\n");
                sb.append("echo png1 > \"").append(framesDir.resolve("frame_0001.png")).append("\"\n");
                sb.append("echo ignore > \"").append(framesDir.resolve("readme.txt")).append("\"\n");
            } else {
                sb.append("echo Invalid data found when processing input >&2\n");
            }
            sb.append("exit ").append(exitCode).append("\n");
            Files.writeString(sh, sb.toString());
            sh.toFile().setExecutable(true);
            return sh;
        }
    }

    private boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}
