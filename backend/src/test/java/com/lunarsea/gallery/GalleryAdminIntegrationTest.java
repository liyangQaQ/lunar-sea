package com.lunarsea.gallery;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end admin gallery tests: role defaults / 403 boundary, real multipart
 * upload with derivative generation, public listing visibility, and deletion
 * with derivative cleanup + original moved to trash.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GalleryAdminIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");
    private static final Pattern UPLOAD_SLUG_PATTERN = Pattern.compile("\"slug\":\"(upload-[^\"]+)\"");
    private static final Path STORAGE = createStorage();
    // 96x128 blue/teal WebP fixture (encoded with Pillow), used to prove WebP originals can be added.
    private static final String TINY_WEBP_BASE64 =
            "UklGRuIAAABXRUJQVlA4INYAAADwBgCdASpgAIAAPm02mUmkIyKhIKgAgA2JZwDHKFAb+r7AFaU3N49vmuw/GbePL/WbnejGSZ302PFj6Yy50/tgAP7w/0Xv/k2v5qfu0xFf+++vvwOphXWEqfKngePF5zlSGowzPmrQbAGPkpURAWSwj1BMUm20xQ2kpvQ+ruSfwpaMEZKqBpJlNTNAXv1je88o5DIwXdqlKBRTgeeyUp85PYOGIjyyZhVAXtcuVopVen1u5WCAcJx979BDLMeJIW6VcTmN1nIRs2PX0Ps6rv17CxrCjoAA";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.gallery.source-dir", () -> STORAGE.resolve("source").toString());
        registry.add("app.gallery.public-dir", () -> STORAGE.resolve("public").toString());
        registry.add("app.gallery.trash-dir", () -> STORAGE.resolve("trash").toString());
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to start embedded PostgreSQL", exception);
        }
    }

    private static Path createStorage() {
        try {
            Path root = Files.createTempDirectory("lunar-gallery-admin-");
            Files.createDirectories(root.resolve("source"));
            Files.createDirectories(root.resolve("public").resolve("thumbs"));
            Files.createDirectories(root.resolve("trash"));
            return root;
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to create test gallery storage", exception);
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
        try (Stream<Path> paths = Files.walk(STORAGE)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Temp directory cleanup is best-effort.
        }
    }

    @Test
    void registeredAccountsDefaultToUserAndCannotManageGallery() throws Exception {
        Reply registered = register("normal_viewer");
        String token = tokenOf(registered.body());
        assertThat(registered.status()).isEqualTo(200);
        assertThat(registered.body()).contains("\"role\":\"USER\"");

        Reply me = send("GET", "/api/v1/auth/me", null, token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body()).contains("\"role\":\"USER\"");

        byte[] png = gradientPng(80, 120);
        Reply upload = upload(token, png, "Normal_123456789.png", "image/png");
        assertThat(upload.status()).isEqualTo(403);
        assertThat(upload.body()).contains("\"code\":403").contains("只有管理员可以管理图库");

        Reply delete = send("DELETE", "/api/v1/admin/gallery/post-1684550815593", null, token);
        assertThat(delete.status()).isEqualTo(403);
        assertThat(delete.body()).contains("\"code\":403").contains("只有管理员可以管理图库");

        Reply anonymousDelete = send("DELETE", "/api/v1/admin/gallery/post-1684550815593", null, null);
        assertThat(anonymousDelete.status()).isEqualTo(401);
        assertThat(anonymousDelete.body()).contains("\"code\":401").contains("请先登录");

        Reply anonymousUpload = upload(null, png, "Anonymous_123456789.png", "image/png");
        assertThat(anonymousUpload.status()).isEqualTo(401);

        Reply stillThere = send("GET", "/api/v1/gallery/post-1684550815593", null, null);
        assertThat(stillThere.status()).isEqualTo(200);
        assertThat(stillThere.body()).contains("\"title\":\"kg\"");
    }

    @Test
    void adminCanUploadAndDeleteWithSyncedFilesAndCounts() throws Exception {
        Reply registered = register("gallery_admin");
        String token = tokenOf(registered.body());
        assertThat(registered.body()).contains("\"role\":\"USER\"");

        promote("gallery_admin");
        Reply me = send("GET", "/api/v1/auth/me", null, token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body()).contains("\"role\":\"ADMIN\"");

        byte[] png = gradientPng(1200, 2400);
        Reply upload = upload(token, png, "Sunset_123456789.png", "image/png");
        assertThat(upload.status()).isEqualTo(201);
        String body = upload.body();
        assertThat(body)
                .contains("\"code\":0")
                .contains("\"title\":\"Sunset\"")
                .contains("\"subtitle\":\"SHAFT · No. 123456789\"")
                .contains("\"sourceFile\":\"Sunset_123456789.png\"")
                .contains("\"sourceId\":\"123456789\"")
                .contains("\"sourcePage\":1")
                .contains("\"sourcePages\":1")
                .contains("\"fileFormat\":\"PNG\"")
                .contains("\"fileSize\":" + png.length)
                .contains("\"width\":1200")
                .contains("\"height\":2400")
                .contains("\"orientation\":\"portrait\"")
                .contains("\"author\":\"未署名\"")
                .contains("\"location\":\"shaft\"")
                .contains("\"category\":{\"slug\":\"crimson\"")
                .contains("\"tags\":[\"竖幅\",\"PNG\"]")
                .contains("\"imageUrl\":\"/gallery/upload-")
                .contains(".jpg\"")
                .contains("\"thumbnailUrl\":\"/gallery/thumbs/upload-")
                .contains("由管理员上传");
        String slug = uploadSlug(body);
        assertThat(body).contains("\"slug\":\"" + slug + "\"");
        assertThat(body).contains("\"imageUrl\":\"/gallery/" + slug + ".jpg\"");
        assertThat(body).contains("\"thumbnailUrl\":\"/gallery/thumbs/" + slug + ".jpg\"");

        Path original = STORAGE.resolve("source").resolve("Sunset_123456789.png");
        Path display = STORAGE.resolve("public").resolve(slug + ".jpg");
        Path thumbnail = STORAGE.resolve("public").resolve("thumbs").resolve(slug + ".jpg");
        assertThat(original).exists();
        assertThat(Files.readAllBytes(original)).isEqualTo(png);
        assertThat(display).exists();
        assertThat(thumbnail).exists();
        BufferedImage displayImage = ImageIO.read(display.toFile());
        BufferedImage thumbnailImage = ImageIO.read(thumbnail.toFile());
        assertThat(displayImage.getWidth()).isEqualTo(900);
        assertThat(displayImage.getHeight()).isEqualTo(1800);
        assertThat(thumbnailImage.getWidth()).isEqualTo(260);
        assertThat(thumbnailImage.getHeight()).isEqualTo(520);
        assertThat(displayImage.getRGB(500, 500)).isNotEqualTo(0xFFFFFFFF);

        Reply detail = send("GET", "/api/v1/gallery/" + slug, null, null);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body()).contains("\"title\":\"Sunset\"").contains("\"thumbnailUrl\":\"/gallery/thumbs/" + slug + ".jpg\"");

        Reply firstPage = send("GET", "/api/v1/gallery?sort=curated&size=1", null, null);
        assertThat(firstPage.status()).isEqualTo(200);
        assertThat(firstPage.body()).contains("\"total\":982").contains("\"slug\":\"" + slug + "\"");

        Reply categories = send("GET", "/api/v1/gallery/categories", null, null);
        assertThat(categories.body()).contains("\"total\":346");

        Reply delete = send("DELETE", "/api/v1/admin/gallery/" + slug, null, token);
        assertThat(delete.status()).isEqualTo(200);
        assertThat(delete.body()).contains("\"code\":0");

        assertThat(send("GET", "/api/v1/gallery/" + slug, null, null).status()).isEqualTo(404);
        assertThat(display).doesNotExist();
        assertThat(thumbnail).doesNotExist();
        assertThat(original).doesNotExist();

        Path trashed = findTrashed("Sunset_123456789.png");
        assertThat(trashed).isNotNull();
        assertThat(Files.readAllBytes(trashed)).isEqualTo(png);

        Reply afterDelete = send("GET", "/api/v1/gallery?sort=curated&size=1", null, null);
        assertThat(afterDelete.body()).contains("\"total\":981").doesNotContain(slug);
        Reply categoriesAfter = send("GET", "/api/v1/gallery/categories", null, null);
        assertThat(categoriesAfter.body()).contains("\"total\":345");
    }

    @Test
    void adminUploadValidatesContentAndSupportsWebpOriginals() throws Exception {
        Reply registered = register("upload_admin");
        String token = tokenOf(registered.body());
        promote("upload_admin");

        Reply empty = upload(token, new byte[0], "empty.png", "image/png");
        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.body()).contains("\"code\":400").contains("请选择要添加的图片");

        Reply notAnImage = upload(token, "this is not an image".getBytes(StandardCharsets.UTF_8), "notes.jpg", "image/jpeg");
        assertThat(notAnImage.status()).isEqualTo(400);
        assertThat(notAnImage.body()).contains("\"code\":400");

        byte[] webp = Base64.getDecoder().decode(TINY_WEBP_BASE64);
        Reply uploaded = upload(token, webp, "Midnight_987654321.webp", "image/webp");
        assertThat(uploaded.status()).isEqualTo(201);
        String body = uploaded.body();
        assertThat(body)
                .contains("\"title\":\"Midnight\"")
                .contains("\"sourceFile\":\"Midnight_987654321.webp\"")
                .contains("\"fileFormat\":\"WEBP\"")
                .contains("\"width\":96")
                .contains("\"height\":128")
                .contains("\"orientation\":\"portrait\"")
                .contains("\"tags\":[\"竖幅\",\"WebP\"]");
        String slug = uploadSlug(body);
        Path display = STORAGE.resolve("public").resolve(slug + ".jpg");
        Path thumbnail = STORAGE.resolve("public").resolve("thumbs").resolve(slug + ".jpg");
        assertThat(display).exists();
        assertThat(thumbnail).exists();
        assertThat(ImageIO.read(display.toFile()).getWidth()).isEqualTo(96);
        assertThat(ImageIO.read(thumbnail.toFile()).getHeight()).isEqualTo(128);

        Reply delete = send("DELETE", "/api/v1/admin/gallery/" + slug, null, token);
        assertThat(delete.status()).isEqualTo(200);
        assertThat(display).doesNotExist();
        assertThat(thumbnail).doesNotExist();
        assertThat(findTrashed("Midnight_987654321.webp")).isNotNull();
    }

    private void promote(String username) {
        int updated = jdbcTemplate.update("update users set role = 'ADMIN' where username = ?", username);
        assertThat(updated).isEqualTo(1);
    }

    private Path findTrashed(String filename) throws IOException {
        try (Stream<Path> paths = Files.walk(STORAGE.resolve("trash"))) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equals(filename))
                    .findFirst()
                    .orElse(null);
        }
    }

    private byte[] gradientPng(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = 200 + (int) Math.round(30.0 * x / Math.max(1, width - 1));
                int g = 35 + (int) Math.round(25.0 * y / Math.max(1, height - 1));
                int b = 48;
                image.setRGB(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private Reply register(String username) throws Exception {
        String payload = "{\"email\":\"" + username + "@example.com\",\"username\":\"" + username
                + "\",\"displayName\":\"Gallery Tester\",\"password\":\"lunar1234\"}";
        return send("POST", "/api/v1/auth/register", payload, null);
    }

    private Reply send(String method, String path, String json, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        builder.header("Accept", "application/json");
        if (json != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(json));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body());
    }

    private Reply upload(String token, byte[] bytes, String filename, String contentType) throws Exception {
        String boundary = "----LunarSeaBoundary" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(bytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri("/api/v1/admin/gallery"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body());
    }

    private String tokenOf(String body) {
        Matcher matcher = TOKEN_PATTERN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String uploadSlug(String body) {
        Matcher matcher = UPLOAD_SLUG_PATTERN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private record Reply(int status, String body) {
    }
}
