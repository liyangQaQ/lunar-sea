package com.lunarsea.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Storage configuration supporting seamless switching between local filesystem
 * mode (default for personal desktop use) and S3-compatible cloud object
 * storage (OSS / COS / R2 / AWS S3 / MinIO).
 */
@ConfigurationProperties(prefix = "app.storage")
public record StorageProperties(
        String type,
        String publicBaseUrl,
        S3Properties s3
) {

    public StorageProperties {
        type = (type == null || type.isBlank()) ? "local" : type.trim().toLowerCase();
        publicBaseUrl = normalizeBaseUrl(publicBaseUrl);
        s3 = s3 == null ? new S3Properties("", "auto", "", "", "") : s3;
    }

    public boolean isS3() {
        return "s3".equals(type);
    }

    public record S3Properties(
            String endpoint,
            String region,
            String bucket,
            String accessKey,
            String secretKey
    ) {
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
