package com.fiapx.videoworker.infrastructure.compression;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.ArchiveCompressorGateway;
import org.springframework.stereotype.Component;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Component
public class ZipArchiveCompressorAdapter implements ArchiveCompressorGateway {

    @Override
    public Path compressToZip(List<Path> files, Path zipDestination) {
        if (files == null || files.isEmpty()) {
            throw new PermanentVideoProcessingException(
                    "NO_FRAMES_EXTRACTED",
                    "Nao ha arquivos para compactar no pacote ZIP."
            );
        }

        try {
            if (zipDestination.getParent() != null) {
                Files.createDirectories(zipDestination.getParent());
            }

            try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(zipDestination)))) {
                zos.setLevel(Deflater.DEFAULT_COMPRESSION);

                for (Path file : files) {
                    String entryName = file.getFileName().toString();
                    ZipEntry entry = new ZipEntry(entryName);
                    zos.putNextEntry(entry);
                    try (InputStream is = Files.newInputStream(file)) {
                        is.transferTo(zos);
                    }
                    zos.closeEntry();
                }
                zos.finish();
            }

            return zipDestination;
        } catch (IOException ex) {
            throw new TransientVideoProcessingException(
                    "ZIP_CREATION_ERROR",
                    "Erro ao gerar arquivo ZIP dos frames: " + ex.getMessage(),
                    ex
            );
        }
    }
}
