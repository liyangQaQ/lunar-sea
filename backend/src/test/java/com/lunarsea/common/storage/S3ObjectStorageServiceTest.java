package com.lunarsea.common.storage;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3ObjectStorageServiceTest {

    @Test
    void localModeDisablesCloudStorageWithoutRequiringCredentials() {
        StorageProperties props = new StorageProperties("local", "", null);
        S3ObjectStorageService service = new S3ObjectStorageService(props);
        try {
            assertThat(service.isCloudEnabled()).isFalse();
            assertThatThrownBy(() -> service.createPresignedPut("avatars/u1/test.jpg", "image/jpeg", Duration.ofMinutes(5)))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            service.destroy();
        }
    }

    @Test
    void s3ModeRequiresEndpointBucketAndCredentials() {
        StorageProperties props = new StorageProperties(
                "s3",
                "https://liyang-1556817663.cos.ap-guangzhou.myqcloud.com",
                new StorageProperties.S3Properties("https://cos.ap-guangzhou.myqcloud.com", "ap-guangzhou", "", "", "")
        );
        assertThatThrownBy(() -> new S3ObjectStorageService(props))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("S3_BUCKET");
    }

    @Test
    void cosConfigurationGeneratesVirtualHostedPresignedPutUrl() {
        StorageProperties props = new StorageProperties(
                "s3",
                "https://liyang-1556817663.cos.ap-guangzhou.myqcloud.com",
                new StorageProperties.S3Properties(
                        "https://cos.ap-guangzhou.myqcloud.com",
                        "ap-guangzhou",
                        "liyang-1556817663",
                        "AKIDTEST1234567890",
                        "SECRETTEST1234567890"
                )
        );
        S3ObjectStorageService service = new S3ObjectStorageService(props);
        try {
            assertThat(service.isCloudEnabled()).isTrue();
            ObjectStorageService.PresignedUpload upload = service.createPresignedPut(
                    "/avatars/u1/0123456789abcdef.jpg",
                    "image/jpeg",
                    Duration.ofMinutes(5)
            );
            assertThat(upload.objectKey()).isEqualTo("avatars/u1/0123456789abcdef.jpg");
            assertThat(upload.contentType()).isEqualTo("image/jpeg");
            assertThat(upload.uploadUrl())
                    .startsWith("https://liyang-1556817663.cos.ap-guangzhou.myqcloud.com/avatars/u1/0123456789abcdef.jpg?")
                    .contains("X-Amz-Algorithm=AWS4-HMAC-SHA256")
                    .contains("X-Amz-Signature=");
            assertThat(upload.expiresAt()).isNotNull();
        } finally {
            service.destroy();
        }
    }
}
