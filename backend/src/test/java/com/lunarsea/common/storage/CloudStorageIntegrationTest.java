package com.lunarsea.common.storage;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end verification of cloud object storage mode:
 * presigned avatar uploads + key preservation/cleanup, admin gallery COS
 * upload/delete, and direct COS playback URLs + 302 video redirect + COS
 * subtitle fetching.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(CloudStorageIntegrationTest.InMemoryStorageConfig.class)
class CloudStorageIntegrationTest {

    private static final String CDN_BASE = "https://liyang-1556817663.cos.ap-guangzhou.myqcloud.com";
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");
    private static final Pattern OBJECT_KEY_PATTERN = Pattern.compile("\"objectKey\":\"([^\"]+)\"");
    private static final Pattern SLUG_PATTERN = Pattern.compile("\"slug\":\"(upload-[^\"]+)\"");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.storage.type", () -> "local");
        registry.add("app.storage.public-base-url", () -> CDN_BASE);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private InMemoryObjectStorage storage;

    @TestConfiguration
    static class InMemoryStorageConfig {
        @Bean
        @Primary
        InMemoryObjectStorage inMemoryObjectStorage() {
            return new InMemoryObjectStorage();
        }
    }

    static class InMemoryObjectStorage implements ObjectStorageService {
        final Map<String, byte[]> objects = new ConcurrentHashMap<>();
        final Map<String, String> contentTypes = new ConcurrentHashMap<>();

        @Override
        public boolean isCloudEnabled() {
            return true;
        }

        @Override
        public String putObject(String objectKey, byte[] bytes, String contentType, String cacheControl) {
            objects.put(objectKey, bytes);
            contentTypes.put(objectKey, contentType);
            return "etag-" + bytes.length;
        }

        @Override
        public void deleteObject(String objectKey) {
            if (objectKey != null) {
                objects.remove(objectKey);
                contentTypes.remove(objectKey);
            }
        }

        @Override
        public Optional<byte[]> getObjectBytes(String objectKey) {
            return Optional.ofNullable(objects.get(objectKey));
        }

        @Override
        public Optional<StoredObjectInfo> headObject(String objectKey) {
            byte[] data = objects.get(objectKey);
            if (data == null) {
                return Optional.empty();
            }
            return Optional.of(new StoredObjectInfo(
                    data.length,
                    contentTypes.getOrDefault(objectKey, "application/octet-stream"),
                    "etag-" + data.length
            ));
        }

        @Override
        public PresignedUpload createPresignedPut(String objectKey, String contentType, Duration ttl) {
            return new PresignedUpload(
                    CDN_BASE + "/" + objectKey + "?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Signature=test",
                    objectKey,
                    contentType,
                    Instant.now().plus(ttl)
            );
        }
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to start embedded PostgreSQL", exception);
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @Test
    void avatarPresignUploadPreservesKeyAcrossProfileUpdatesAndCleansUpOldObject() throws Exception {
        String token = register("cos.avatar@example.com", "cos_avatar", "云头像用户");

        // 1. Request presigned upload URL
        HttpResponse<String> presign = sendJson("POST", "/api/v1/account/avatar/presign", token, """
                {"contentType":"image/jpeg","fileSize":12345}
                """);
        assertThat(presign.statusCode()).isEqualTo(200);
        assertThat(presign.body()).contains("\"enabled\":true");
        String firstKey = extract(OBJECT_KEY_PATTERN, presign.body());
        assertThat(firstKey).startsWith("avatars/u").endsWith(".jpg");

        // 2. Saving before uploading to COS fails headObject verification
        HttpResponse<String> missing = sendJson("PUT", "/api/v1/account/avatar", token, """
                {"avatarUrl":null,"avatarKey":"%s","avatarColor":"#2c69e8"}
                """.formatted(firstKey));
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(missing.body()).contains("头像上传尚未完成");

        // 3. Simulate browser direct PUT to COS, then save avatarKey
        storage.putObject(firstKey, new byte[]{1, 2, 3, 4}, "image/jpeg", null);
        HttpResponse<String> saved = sendJson("PUT", "/api/v1/account/avatar", token, """
                {"avatarUrl":null,"avatarKey":"%s","avatarColor":"#0e7c86"}
                """.formatted(firstKey));
        assertThat(saved.statusCode()).isEqualTo(200);
        String expectedUrl = CDN_BASE + "/" + firstKey;
        assertThat(saved.body()).contains("\"avatarUrl\":\"" + expectedUrl + "\"");

        // 4. Updating profile bio without changing avatar keeps avatarKey intact
        HttpResponse<String> profileUpdate = sendJson("PUT", "/api/v1/account/profile", token, """
                {"displayName":"云头像用户","username":"cos_avatar","bio":"简介已更新","avatarUrl":"%s","avatarColor":"#0e7c86"}
                """.formatted(expectedUrl));
        assertThat(profileUpdate.statusCode()).isEqualTo(200);
        assertThat(storage.objects).containsKey(firstKey);
        String storedKey = jdbcTemplate.queryForObject(
                "select avatar_key from users where username = 'cos_avatar'", String.class);
        assertThat(storedKey).isEqualTo(firstKey);

        // 5. Rejects another user's avatarKey path
        HttpResponse<String> hijacked = sendJson("PUT", "/api/v1/account/avatar", token, """
                {"avatarUrl":null,"avatarKey":"avatars/u999999/0123456789abcdef0123456789abcdef.jpg","avatarColor":"#0e7c86"}
                """);
        assertThat(hijacked.statusCode()).isEqualTo(400);

        // 6. Replacing avatar deletes the previous COS object
        HttpResponse<String> secondPresign = sendJson("POST", "/api/v1/account/avatar/presign", token, """
                {"contentType":"image/png","fileSize":2048}
                """);
        String secondKey = extract(OBJECT_KEY_PATTERN, secondPresign.body());
        storage.putObject(secondKey, new byte[]{5, 6, 7, 8}, "image/png", null);
        HttpResponse<String> replaced = sendJson("PUT", "/api/v1/account/avatar", token, """
                {"avatarUrl":null,"avatarKey":"%s","avatarColor":"#0e7c86"}
                """.formatted(secondKey));
        assertThat(replaced.statusCode()).isEqualTo(200);
        assertThat(storage.objects).doesNotContainKey(firstKey);
        assertThat(storage.objects).containsKey(secondKey);
    }

    @Test
    void galleryAdminUploadsAndDeletesObjectsInCloudStorage() throws Exception {
        String token = register("cos.admin@example.com", "cos_admin", "云图库管理员");
        jdbcTemplate.update("update users set role = 'ADMIN' where username = 'cos_admin'");

        byte[] png = samplePng(120, 180);
        HttpResponse<String> uploaded = uploadGalleryPng(token, "cloud-art.png", png);
        assertThat(uploaded.statusCode()).isEqualTo(201);
        String slug = extract(SLUG_PATTERN, uploaded.body());
        assertThat(uploaded.body())
                .contains("\"imageUrl\":\"" + CDN_BASE + "/gallery/" + slug + ".jpg\"")
                .contains("\"thumbnailUrl\":\"" + CDN_BASE + "/gallery/thumbs/" + slug + ".jpg\"");

        assertThat(storage.objects).containsKey("gallery/" + slug + ".jpg");
        assertThat(storage.objects).containsKey("gallery/thumbs/" + slug + ".jpg");
        String originalKey = jdbcTemplate.queryForObject(
                "select original_key from gallery_images where slug = ?", String.class, slug);
        assertThat(storage.objects).containsKey(originalKey);

        HttpResponse<String> deleted = sendJson("DELETE", "/api/v1/admin/gallery/" + slug, token, null);
        assertThat(deleted.statusCode()).isEqualTo(200);
        assertThat(storage.objects)
                .doesNotContainKey("gallery/" + slug + ".jpg")
                .doesNotContainKey("gallery/thumbs/" + slug + ".jpg")
                .doesNotContainKey(originalKey);
    }

    @Test
    void playbackReturnsDirectCosVideoUrlRedirectsStreamAndConvertsCloudSubtitles() throws Exception {
        Long workId = jdbcTemplate.queryForObject("select id from works order by id asc limit 1", Long.class);
        String workSlug = jdbcTemplate.queryForObject("select slug from works where id = ?", String.class, workId);
        Long episodeId = jdbcTemplate.queryForObject("""
                insert into work_episodes (work_id, season_number, episode_number, title, duration_seconds, thumbnail_key)
                values (?, 9, 1, '云端测试集', 120, 'thumbnails/demo/s09e01.jpg')
                returning id
                """, Long.class, workId);
        Long videoId = jdbcTemplate.queryForObject("""
                insert into episode_videos (episode_id, label, file_path, mime_type, width, height, video_codec, audio_codec, is_default, sort_order)
                values (?, '1080P', 'library/anime/demo/s09e01/video.mp4', 'video/mp4', 1920, 1080, 'H.264', 'AAC', true, 1)
                returning id
                """, Long.class, episodeId);
        Long subtitleId = jdbcTemplate.queryForObject("""
                insert into episode_subtitles (episode_id, label, language, file_path, format, is_default, sort_order)
                values (?, '简体中文', 'zh-hans', 'subtitles/demo/s09e01.zh.srt', 'srt', true, 1)
                returning id
                """, Long.class, episodeId);

        String srt = "1\n00:00:01,000 --> 00:00:03,000\n你好，月海云端字幕\n";
        storage.putObject("subtitles/demo/s09e01.zh.srt", srt.getBytes(StandardCharsets.UTF_8), "text/plain", null);

        HttpResponse<String> playback = sendJson("GET", "/api/v1/works/" + workSlug + "/playback", null, null);
        assertThat(playback.statusCode()).isEqualTo(200);
        assertThat(playback.body())
                .contains("\"streamUrl\":\"" + CDN_BASE + "/library/anime/demo/s09e01/video.mp4\"")
                .contains("\"thumbnailUrl\":\"" + CDN_BASE + "/thumbnails/demo/s09e01.jpg\"");

        HttpResponse<String> streamRedirect = sendJson("GET", "/api/v1/playback/videos/" + videoId + "/stream", null, null);
        assertThat(streamRedirect.statusCode()).isEqualTo(302);
        assertThat(streamRedirect.headers().firstValue("Location"))
                .contains(CDN_BASE + "/library/anime/demo/s09e01/video.mp4");

        HttpResponse<String> subtitleResp = sendJson("GET", "/api/v1/playback/subtitles/" + subtitleId + "/vtt", null, null);
        assertThat(subtitleResp.statusCode()).isEqualTo(200);
        assertThat(subtitleResp.body())
                .startsWith("WEBVTT")
                .contains("你好，月海云端字幕");
    }

    private String register(String email, String username, String displayName) throws Exception {
        HttpResponse<String> resp = sendJson("POST", "/api/v1/auth/register", null, """
                {"email":"%s","username":"%s","displayName":"%s","password":"password123"}
                """.formatted(email, username, displayName));
        assertThat(resp.statusCode()).isEqualTo(200);
        return extract(TOKEN_PATTERN, resp.body());
    }

    private HttpResponse<String> sendJson(String method, String path, String token, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (json != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> uploadGalleryPng(String token, String filename, byte[] bytes) throws Exception {
        String boundary = "----LunarCosTest" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: image/png\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/admin/gallery"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static byte[] samplePng(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, 0x2c69e8);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static String extract(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("Match %s in %s", pattern, body).isTrue();
        return matcher.group(1);
    }
}
