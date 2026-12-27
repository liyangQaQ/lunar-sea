package com.lunarsea.common.storage;

import org.springframework.stereotype.Component;

/**
 * Resolves persisted object keys into browser-accessible URLs.
 *
 * <p>In local mode (when {@code app.storage.public-base-url} is blank), the
 * resolver returns the existing local API / static URL untouched so local
 * desktop setups continue working with zero changes. Once deployed to cloud
 * object storage + CDN, setting {@code STORAGE_PUBLIC_BASE_URL} automatically
 * serves stored object keys from the CDN without altering database rows.</p>
 */
@Component
public class StorageUrlResolver {

    private final StorageProperties properties;

    public StorageUrlResolver(StorageProperties properties) {
        this.properties = properties;
    }

    public String resolvePublicUrl(String objectKey, String localFallbackUrl) {
        String baseUrl = properties.publicBaseUrl();
        if (!baseUrl.isEmpty() && objectKey != null && !objectKey.isBlank()) {
            return baseUrl + "/" + stripLeadingSlashes(objectKey.trim().replace('\\', '/'));
        }
        return localFallbackUrl;
    }

    /**
     * Rewrites persisted reading illustration API paths to CDN/object-storage
     * URLs when {@code app.storage.public-base-url} is configured, keeping
     * local mode HTML completely unchanged.
     */
    public String rewriteChapterHtml(String html, String bookSlug) {
        String baseUrl = properties.publicBaseUrl();
        if (baseUrl.isEmpty() || html == null || html.isEmpty() || bookSlug == null || bookSlug.isBlank()) {
            return html;
        }
        String localPrefix = "/api/v1/reading/books/" + bookSlug + "/images/";
        String cdnPrefix = baseUrl + "/books/illustrations/" + bookSlug + "/";
        return html.replace(localPrefix, cdnPrefix);
    }

    private static String stripLeadingSlashes(String value) {
        int index = 0;
        while (index < value.length() && value.charAt(index) == '/') {
            index++;
        }
        return value.substring(index);
    }
}
