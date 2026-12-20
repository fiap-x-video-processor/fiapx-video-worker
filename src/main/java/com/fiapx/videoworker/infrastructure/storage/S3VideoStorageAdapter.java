package com.fiapx.videoworker.infrastructure.storage;

import com.fiapx.videoworker.domain.exception.PermanentVideoProcessingException;
import com.fiapx.videoworker.domain.exception.TransientVideoProcessingException;
import com.fiapx.videoworker.domain.gateway.VideoStorageGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class S3VideoStorageAdapter implements VideoStorageGateway {

    private static final Logger log = LoggerFactory.getLogger(S3VideoStorageAdapter.class);

    private final S3Client s3Client;

    public S3VideoStorageAdapter(S3Client s3Client) {
        this.s3Client = s3Client;
    }

    @Override
    public boolean objectExists(String bucket, String key) {
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .build());
            return true;
        } catch (NoSuchKeyException ex) {
            return false;
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return false;
            }
            throw new TransientVideoProcessingException(
                    "S3_HEAD_ERROR",
                    "Erro temporario ao consultar objeto no S3: " + ex.getMessage(),
                    ex
            );
        } catch (SdkException ex) {
            throw new TransientVideoProcessingException(
                    "S3_CONNECTIVITY_ERROR",
                    "Erro de comunicacao com o S3: " + ex.getMessage(),
                    ex
            );
        }
    }

    @Override
    public void downloadVideo(String bucket, String key, Path destination) {
        try {
            if (destination.getParent() != null) {
                Files.createDirectories(destination.getParent());
            }
            Files.deleteIfExists(destination);

            log.debug("Baixando video de s3://{}/{} para {}", bucket, key, destination);
            s3Client.getObject(
                    GetObjectRequest.builder().bucket(bucket).key(key).build(),
                    ResponseTransformer.toFile(destination)
            );
        } catch (NoSuchKeyException | NoSuchBucketException ex) {
            throw new PermanentVideoProcessingException(
                    "RAW_VIDEO_NOT_FOUND",
                    "Arquivo de video nao encontrado no storage: s3://" + bucket + "/" + key,
                    ex
            );
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                throw new PermanentVideoProcessingException(
                        "RAW_VIDEO_NOT_FOUND",
                        "Arquivo de video nao encontrado no storage: s3://" + bucket + "/" + key,
                        ex
                );
            }
            throw new TransientVideoProcessingException(
                    "S3_DOWNLOAD_ERROR",
                    "Falha temporaria ao baixar video do S3: " + ex.getMessage(),
                    ex
            );
        } catch (IOException | SdkException ex) {
            throw new TransientVideoProcessingException(
                    "S3_DOWNLOAD_ERROR",
                    "Erro de I/O ou rede ao baixar video do S3: " + ex.getMessage(),
                    ex
            );
        }
    }

    @Override
    public void uploadZip(String bucket, String key, Path zipFile) {
        try {
            log.debug("Enviando ZIP {} para s3://{}/{}", zipFile, bucket, key);
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType("application/zip")
                            .build(),
                    RequestBody.fromFile(zipFile)
            );
        } catch (SdkException ex) {
            throw new TransientVideoProcessingException(
                    "S3_UPLOAD_ERROR",
                    "Falha temporaria ao enviar ZIP para o S3: " + ex.getMessage(),
                    ex
            );
        }
    }
}
