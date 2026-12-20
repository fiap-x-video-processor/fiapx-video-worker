package com.fiapx.videoworker.infrastructure.compression;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZipArchiveCompressorAdapterTest {

    private final ZipArchiveCompressorAdapter adapter = new ZipArchiveCompressorAdapter();

    @Test
    void shouldCompressFilesIntoValidZipArchive(@TempDir Path tempDir) throws Exception {
        Path frame1 = tempDir.resolve("frame_0001.png");
        Path frame2 = tempDir.resolve("frame_0002.png");
        Files.writeString(frame1, "fake-png-1", StandardCharsets.UTF_8);
        Files.writeString(frame2, "fake-png-2", StandardCharsets.UTF_8);

        Path zipDest = tempDir.resolve("out/frames.zip");
        Path result = adapter.compressToZip(List.of(frame1, frame2), zipDest);

        assertThat(result).exists();
        List<String> entries = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(result))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.add(entry.getName());
            }
        }
        assertThat(entries).containsExactly("frame_0001.png", "frame_0002.png");
    }

    @Test
    void shouldThrowPermanentExceptionWhenFileListIsEmpty(@TempDir Path tempDir) {
        assertThatThrownBy(() -> adapter.compressToZip(List.of(), tempDir.resolve("empty.zip")))
                .isInstanceOf(PermanentVideoProcessingException.class);
    }
}
