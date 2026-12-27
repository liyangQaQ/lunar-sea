package com.lunarsea.common.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * S3-compatible object storage client configured via {@link StorageProperties}.
 *
 * <p>Uses virtual-hosted-style addressing with chunked encoding disabled so it
 * works cleanly with Tencent Cloud COS, Aliyun OSS, Cloudflare R2 and AWS S3.</p>
 */
@Service
public class S3ObjectStorageService implements ObjectStorageService, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(S3ObjectStorageService.class);

    private final boolean cloudEnabled;
    private final String bucket;
    private final S3Client s3Client;
    private final S3Presigner s3Presigner;

    public S3ObjectStorageService(StorageProperties properties) {
        if (properties == null || !properties.isS3()) {
            this.cloudEnabled = false;
            this.bucket = "";
            this.s3Client = null;
            this.s3Presigner = null;
            return;
        }

        StorageProperties.S3Properties s3 = properties.s3();
        String endpoint = trimToEmpty(s3.endpoint());
        String region = trimToEmpty(s3.region());
        String configuredBucket = trimToEmpty(s3.bucket());
        String accessKey = trimToEmpty(s3.accessKey());
        String secretKey = trimToEmpty(s3.secretKey());

        if (endpoint.isEmpty() || configuredBucket.isEmpty() || accessKey.isEmpty() || secretKey.isEmpty()) {
            throw new IllegalStateException(
                    "STORAGE_TYPE=s3 requires S3_ENDPOINT, S3_BUCKET, S3_ACCESS_KEY and S3_SECRET_KEY");
        }
        if (region.isEmpty()) {
            region = "auto";
        }

        URI endpointUri = URI.create(endpoint);
        StaticCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(
                AwsBasicCredentials.create(accessKey, secretKey));
        S3Configuration serviceConfig = S3Configuration.builder()
                .chunkedEncodingEnabled(false)
                .build();

        this.cloudEnabled = true;
        this.bucket = configuredBucket;
        this.s3Client = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .endpointOverride(endpointUri)
                .region(Region.of(region))
                .credentialsProvider(credentialsProvider)
                .serviceConfiguration(serviceConfig)
                .build();
        this.s3Presigner = S3Presigner.builder()
                .endpointOverride(endpointUri)
                .region(Region.of(region))
                .credentialsProvider(credentialsProvider)
                .serviceConfiguration(serviceConfig)
                .build();

        log.info("S3 object storage enabled (bucket={}, region={}, endpoint={})",
                this.bucket, region, endpointUri);
    }

    @Override
    public boolean isCloudEnabled() {
        return cloudEnabled;
    }

    @Override
    public String putObject(String objectKey, byte[] bytes, String contentType, String cacheControl) {
        requireCloudEnabled();
        String normalizedKey = normalizeKey(objectKey);
        PutObjectRequest.Builder builder = PutObjectRequest.builder()
                .bucket(bucket)
                .key(normalizedKey)
                .contentLength((long) bytes.length);
        if (contentType != null && !contentType.isBlank()) {
            builder.contentType(contentType.trim());
        }
        if (cacheControl != null && !cacheControl.isBlank()) {
            builder.cacheControl(cacheControl.trim());
        }
        PutObjectResponse response = s3Client.putObject(builder.build(), RequestBody.fromBytes(bytes));
        return stripQuotes(response.eTag());
    }

    @Override
    public void deleteObject(String objectKey) {
        if (!cloudEnabled || objectKey == null || objectKey.isBlank()) {
            return;
        }
        String normalizedKey = normalizeKey(objectKey);
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(normalizedKey)
                    .build());
        } catch (S3Exception exception) {
            if (exception.statusCode() != 404) {
                log.warn("Unable to delete S3 object {}: {}", normalizedKey, exception.getMessage());
            }
        }
    }

    @Override
    public Optional<byte[]> getObjectBytes(String objectKey) {
        requireCloudEnabled();
        String normalizedKey = normalizeKey(objectKey);
        try {
            ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(normalizedKey)
                    .build());
            return Optional.of(bytes.asByteArray());
        } catch (NoSuchKeyException exception) {
            return Optional.empty();
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public Optional<StoredObjectInfo> headObject(String objectKey) {
        requireCloudEnabled();
        String normalizedKey = normalizeKey(objectKey);
        try {
            HeadObjectResponse response = s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(normalizedKey)
                    .build());
            long length = response.contentLength() == null ? 0L : response.contentLength();
            return Optional.of(new StoredObjectInfo(length, response.contentType(), stripQuotes(response.eTag())));
        } catch (NoSuchKeyException exception) {
            return Optional.empty();
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    @Override
    public PresignedUpload createPresignedPut(String objectKey, String contentType, Duration ttl) {
        requireCloudEnabled();
        String normalizedKey = normalizeKey(objectKey);
        Duration effectiveTtl = (ttl == null || ttl.isNegative() || ttl.isZero())
                ? Duration.ofMinutes(5)
                : ttl;
        String effectiveContentType = (contentType == null || contentType.isBlank())
                ? "application/octet-stream"
                : contentType.trim();

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(normalizedKey)
                .contentType(effectiveContentType)
                .build();
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(effectiveTtl)
                .putObjectRequest(putRequest)
                .build();
        PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(presignRequest);
        Instant expiresAt = presigned.expiration() != null
                ? presigned.expiration()
                : Instant.now().plus(effectiveTtl);
        return new PresignedUpload(presigned.url().toString(), normalizedKey, effectiveContentType, expiresAt);
    }

    @Override
    public void destroy() {
        if (s3Presigner != null) {
            s3Presigner.close();
        }
        if (s3Client != null) {
            s3Client.close();
        }
    }

    private void requireCloudEnabled() {
        if (!cloudEnabled) {
            throw new IllegalStateException("Cloud object storage is not enabled (STORAGE_TYPE != s3)");
        }
    }

    private static String normalizeKey(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Object key cannot be null");
        }
        String normalized = raw.trim().replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Object key cannot be blank");
        }
        return normalized;
    }

    private static String trimToEmpty(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static String stripQuotes(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
