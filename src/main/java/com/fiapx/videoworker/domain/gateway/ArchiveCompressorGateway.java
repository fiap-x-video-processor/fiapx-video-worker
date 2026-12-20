package com.fiapx.videoworker.domain.gateway;

import java.nio.file.Path;
import java.util.List;

public interface ArchiveCompressorGateway {

    Path compressToZip(List<Path> files, Path zipDestination);
}
