package com.fiapx.videoworker.domain.gateway;

import java.nio.file.Path;

public interface VideoStorageGateway {

    boolean objectExists(String bucket, String key);

    void downloadVideo(String bucket, String key, Path destination);

    void uploadZip(String bucket, String key, Path zipFile);
}
