package com.lunarsea.common.storage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StorageUrlResolverTest {

    @Test
    void localModeKeepsLocalFallbackUrlsAndChapterHtmlUntouched() {
        StorageProperties props = new StorageProperties("local", "", null);
        StorageUrlResolver resolver = new StorageUrlResolver(props);

        assertThat(props.isS3()).isFalse();
        assertThat(resolver.resolvePublicUrl("gallery/post-1.webp", "/gallery/post-1.webp"))
                .isEqualTo("/gallery/post-1.webp");
        String html = "<p><img src=\"/api/v1/reading/books/demo/images/0123456789abcdef.webp\" /></p>";
        assertThat(resolver.rewriteChapterHtml(html, "demo")).isEqualTo(html);
    }

    @Test
    void cloudModeResolvesObjectKeysAndRewritesChapterIllustrationsToCdn() {
        StorageProperties props = new StorageProperties("s3", "https://cdn.lunarsea.example/", null);
        StorageUrlResolver resolver = new StorageUrlResolver(props);

        assertThat(props.isS3()).isTrue();
        assertThat(resolver.resolvePublicUrl("gallery/post-1.webp", "/gallery/post-1.webp"))
                .isEqualTo("https://cdn.lunarsea.example/gallery/post-1.webp");
        assertThat(resolver.resolvePublicUrl(null, "/posters/demo.svg"))
                .isEqualTo("/posters/demo.svg");

        String html = "<p><img src=\"/api/v1/reading/books/demo/images/0123456789abcdef.webp\" /></p>";
        assertThat(resolver.rewriteChapterHtml(html, "demo"))
                .isEqualTo("<p><img src=\"https://cdn.lunarsea.example/books/illustrations/demo/0123456789abcdef.webp\" /></p>");
    }
}
