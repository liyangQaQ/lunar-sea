package com.lunarsea.common.storage;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Abstraction over cloud object storage (S3-compatible: Tencent COS, Aliyun OSS,
 * Cloudflare R2, AWS S3, MinIO). When {@code app.storage.type} is {@code local},
 * {@link #isCloudEnabled()} returns {@code false} and callers continue using the
 * local filesystem workflow untouched.
 */
public interface ObjectStorageService {

    boolean isCloudEnabled();

    String putObject(String objectKey, byte[] bytes, String contentType, String cacheControl);

    void deleteObject(String objectKey);

    Optional<byte[]> getObjectBytes(String objectKey);

    Optional<StoredObjectInfo> headObject(String objectKey);

    PresignedUpload createPresignedPut(String objectKey, String contentType, Duration ttl);

    record StoredObjectInfo(
            long contentLength,
            String contentType,
            String etag
    ) {
    }

    record PresignedUpload(
            String uploadUrl,
            String objectKey,
            String contentType,
            Instant expiresAt
    ) {
    }
}
