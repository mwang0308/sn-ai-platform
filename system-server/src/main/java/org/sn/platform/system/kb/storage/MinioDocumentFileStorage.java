package org.sn.platform.system.kb.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sn.platform.system.kb.persistence.KbDocumentFileEntity;
import org.springframework.stereotype.Component;

@Component
public class MinioDocumentFileStorage implements DocumentFileStorage {

    private static final Logger log = LoggerFactory.getLogger(MinioDocumentFileStorage.class);

    private final MinioClient minioClient;
    private final MinioStorageProperties properties;

    public MinioDocumentFileStorage(MinioClient minioClient, MinioStorageProperties properties) {
        this.minioClient = minioClient;
        this.properties = properties;
    }

    @Override
    public StoredObject store(String documentId, String fileName, String contentType, byte[] content) {
        Objects.requireNonNull(content, "content");
        String bucket = properties.getBucket();
        String objectKey = buildObjectKey(properties.getBasePath(), documentId, fileName);
        try {
            log.info("[MinIO文件存储] 准备上传文件 documentId={} bucket={} objectKey={} fileName={} contentType={} size={}",
                    documentId, bucket, objectKey, fileName, normalizeContentType(contentType), content.length);
            ensureBucketExists(bucket);
            try (ByteArrayInputStream in = new ByteArrayInputStream(content)) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(bucket)
                                .object(objectKey)
                                .stream(in, content.length, -1)
                                .contentType(normalizeContentType(contentType))
                                .build()
                );
            }
            log.info("[MinIO文件存储] 文件上传完成 documentId={} bucket={} objectKey={} size={}",
                    documentId, bucket, objectKey, content.length);
            return new StoredObject(bucket, objectKey);
        } catch (Exception ex) {
            log.error("[MinIO文件存储] 文件上传失败 documentId={} bucket={} objectKey={} fileName={} error={}",
                    documentId, bucket, objectKey, fileName, ex.getMessage(), ex);
            throw new IllegalStateException("Failed to store file in MinIO: " + fileName, ex);
        }
    }

    @Override
    public byte[] load(KbDocumentFileEntity file) {
        if (file == null) {
            return null;
        }
        if (file.getStorageBucket() == null || file.getStorageBucket().isBlank()
                || file.getStorageObjectKey() == null || file.getStorageObjectKey().isBlank()) {
            if (file.getContent() != null && file.getContent().length > 0) {
                log.info("[MinIO文件存储] 文件缺少对象存储位置，使用数据库历史内容 documentId={} fileName={} size={}",
                        file.getDocumentId(), file.getFileName(), file.getContent().length);
                return file.getContent();
            }
            throw new IllegalStateException("Missing MinIO storage location for document file: " + file.getDocumentId());
        }
        log.info("[MinIO文件存储] 准备读取文件 documentId={} bucket={} objectKey={} fileName={}",
                file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey(), file.getFileName());
        try (InputStream in = minioClient.getObject(
                GetObjectArgs.builder()
                        .bucket(file.getStorageBucket())
                        .object(file.getStorageObjectKey())
                        .build()
        )) {
            byte[] bytes = in.readAllBytes();
            log.info("[MinIO文件存储] 文件读取完成 documentId={} bucket={} objectKey={} size={}",
                    file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey(), bytes.length);
            return bytes;
        } catch (Exception ex) {
            log.error("[MinIO文件存储] 文件读取失败 documentId={} bucket={} objectKey={} error={}",
                    file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey(), ex.getMessage(), ex);
            throw new IllegalStateException("Failed to load file from MinIO: " + file.getStorageObjectKey(), ex);
        }
    }

    @Override
    public void delete(KbDocumentFileEntity file) {
        if (file == null) {
            return;
        }
        if (file.getStorageBucket() == null || file.getStorageBucket().isBlank()
                || file.getStorageObjectKey() == null || file.getStorageObjectKey().isBlank()) {
            log.info("[MinIO文件存储] 文件没有对象存储位置，跳过 MinIO 删除 documentId={} fileName={}",
                    file.getDocumentId(), file.getFileName());
            return;
        }
        try {
            log.info("[MinIO文件存储] 准备删除文件 documentId={} bucket={} objectKey={} fileName={}",
                    file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey(), file.getFileName());
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(file.getStorageBucket())
                            .object(file.getStorageObjectKey())
                            .build()
            );
            log.info("[MinIO文件存储] 文件删除完成 documentId={} bucket={} objectKey={}",
                    file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey());
        } catch (Exception ex) {
            log.error("[MinIO文件存储] 文件删除失败 documentId={} bucket={} objectKey={} error={}",
                    file.getDocumentId(), file.getStorageBucket(), file.getStorageObjectKey(), ex.getMessage(), ex);
            throw new IllegalStateException("Failed to delete file from MinIO: " + file.getStorageObjectKey(), ex);
        }
    }

    private void ensureBucketExists(String bucket) throws Exception {
        boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
        if (!exists) {
            log.info("[MinIO文件存储] bucket 不存在，准备创建 bucket={}", bucket);
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            log.info("[MinIO文件存储] bucket 创建完成 bucket={}", bucket);
        }
    }

    private static String buildObjectKey(String basePath, String documentId, String fileName) {
        String normalizedName = fileName == null || fileName.isBlank()
                ? "upload.bin"
                : fileName.replace("\\", "_").replace("/", "_").trim();
        String normalizedBasePath = normalizePathSegment(basePath);
        String normalizedDocumentId = normalizePathSegment(documentId);
        String prefix = normalizedBasePath == null ? "kb" : normalizedBasePath;
        String docPart = normalizedDocumentId == null ? "unknown" : normalizedDocumentId;
        return prefix + "/" + docPart + "/" + normalizedName;
    }

    private static String normalizePathSegment(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().replace("\\", "/");
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        normalized = normalized.replaceAll("/+", "/");
        return normalized.isBlank() ? null : normalized;
    }

    private static String normalizeContentType(String contentType) {
        return (contentType == null || contentType.isBlank())
                ? "application/octet-stream"
                : contentType;
    }
}
