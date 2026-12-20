package com.fiapx.videoworker.infrastructure.storage;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class S3VideoStorageAdapterTest {

    @Mock
    private S3Client s3Client;

    private S3VideoStorageAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new S3VideoStorageAdapter(s3Client);
    }

    @Test
    void shouldReturnTrueWhenObjectExists() {
        when(s3Client.headObject(any(HeadObjectRequest.class))).thenReturn(HeadObjectResponse.builder().build());

        assertThat(adapter.objectExists("bucket", "key")).isTrue();
    }

    @Test
    void shouldReturnFalseWhenObjectNotFound() {
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().message("not found").build());

        assertThat(adapter.objectExists("bucket", "key")).isFalse();
    }

    @Test
    void shouldThrowPermanentExceptionWhenRawVideoIsMissing(@TempDir Path tempDir) {
        when(s3Client.getObject(any(GetObjectRequest.class), any(ResponseTransformer.class)))
                .thenThrow(NoSuchKeyException.builder().message("missing").build());

        assertThatThrownBy(() -> adapter.downloadVideo("bucket", "raw/missing.mp4", tempDir.resolve("in.mp4")))
                .isInstanceOf(PermanentVideoProcessingException.class)
                .hasMessageContaining("nao encontrado");
    }

    @Test
    void shouldThrowTransientExceptionOnS3ServerError(@TempDir Path tempDir) {
        when(s3Client.getObject(any(GetObjectRequest.class), any(ResponseTransformer.class)))
                .thenThrow(S3Exception.builder().statusCode(503).message("unavailable").build());

        assertThatThrownBy(() -> adapter.downloadVideo("bucket", "raw/v.mp4", tempDir.resolve("in.mp4")))
                .isInstanceOf(TransientVideoProcessingException.class);
    }

    @Test
    void shouldUploadZipWithApplicationZipContentType(@TempDir Path tempDir) throws Exception {
        Path zip = tempDir.resolve("frames.zip");
        Files.writeString(zip, "zip-bytes");

        adapter.uploadZip("bucket", "processed/u/v/frames.zip", zip);

        verify(s3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }
}
