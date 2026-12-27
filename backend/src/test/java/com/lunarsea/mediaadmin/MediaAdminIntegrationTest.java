package com.lunarsea.mediaadmin;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Administrator resource import tests. Heavy local tools are referenced through
 * the same configuration properties as the application; the test uses a tiny
 * embedded MP4 fixture and a short TXT novel so real ffmpeg remuxing, subtitle
 * discovery/conversion, artwork endpoints and the Python novel importer are all
 * exercised without touching any user media.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MediaAdminIntegrationTest {

    private static final Path PROJECT_ROOT = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize().getParent();
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Path WORK = createWorkDirectory();
    private static final Path MEDIA_ROOT = WORK.resolve("media");
    private static final Path SOURCES = WORK.resolve("sources");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");
    private static final Pattern SLUG_PATTERN = Pattern.compile("\"slug\":\"([^\"]+)\"");
    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile("\"videos\":\\[\\{\"id\":(\\d+)");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.media.root", MEDIA_ROOT::toString);
        registry.add("app.media-admin.ffmpeg", () -> "D:/JianyingPro/11.6.0.14552/ffmpeg.exe");
        registry.add("app.media-admin.python-executable", () -> "D:/python_version/python3.14.6/python.exe");
        registry.add("app.media-admin.python-path", () -> PROJECT_ROOT.resolve(".cache/pydeps").toString());
        registry.add("app.media-admin.scripts-dir", () -> PROJECT_ROOT.resolve("scripts").toString());
        registry.add("app.media-admin.novel-dsn", MediaAdminIntegrationTest::novelDsn);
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

    private static Path createWorkDirectory() {
        try {
            Path root = Files.createTempDirectory("lunar-sea-media-admin-");
            Files.createDirectories(root.resolve("media"));
            Files.createDirectories(root.resolve("sources"));
            return root;
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to create media admin test directories", exception);
        }
    }

    private static String novelDsn() {
        String jdbc = POSTGRES.getJdbcUrl("postgres", "postgres");
        String rest = jdbc.substring("jdbc:".length());
        int query = rest.indexOf('?');
        if (query >= 0) {
            rest = rest.substring(0, query);
        }
        rest = rest.substring("postgresql://".length());
        return "postgresql://postgres@" + rest;
    }

    @AfterAll
    static void shutdown() throws IOException {
        POSTGRES.close();
        try (Stream<Path> paths = Files.walk(WORK)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
            // Best effort cleanup.
        }
    }

    @Test
    void resourceEndpointsRequireAdminAndValidateInput() throws Exception {
        byte[] fixture = fixtureBytes();
        String simpleVideoRequest = "{\"type\":\"movie\",\"title\":\"未授权\",\"sourcePath\":\"x\"}";
        assertThat(send("POST", "/api/v1/admin/media/videos", simpleVideoRequest, null).status()).isEqualTo(401);

        Reply viewer = register("media_viewer");
        String viewerToken = tokenOf(viewer.body());
        Reply forbiddenVideo = send("POST", "/api/v1/admin/media/videos", simpleVideoRequest, viewerToken);
        assertThat(forbiddenVideo.status()).isEqualTo(403);
        assertThat(forbiddenVideo.body()).contains("只有管理员可以管理资源");
        Reply forbiddenNovel = uploadMultipart(viewerToken, "/api/v1/admin/media/novels", fixture, "notes.txt", "text/plain");
        assertThat(forbiddenNovel.status()).isEqualTo(403);
        assertThat(forbiddenNovel.body()).contains("只有管理员可以管理资源");
        assertThat(uploadMultipart(null, "/api/v1/admin/media/novels", fixture, "notes.txt", "text/plain").status()).isEqualTo(401);

        Reply checkAdmin = register("media_check_admin");
        String adminToken = tokenOf(checkAdmin.body());
        promote("media_check_admin");
        Reply invalidType = send("POST", "/api/v1/admin/media/videos",
                "{\"type\":\"podcast\",\"title\":\"播客\",\"sourcePath\":\"" + escapeJson(SOURCES.toString()) + "\"}", adminToken);
        assertThat(invalidType.status()).isEqualTo(400);
        assertThat(invalidType.body()).contains("movie、tv 或 anime");

        Reply missingPath = send("POST", "/api/v1/admin/media/videos",
                "{\"type\":\"movie\",\"title\":\"不存在\",\"sourcePath\":\"Z:/definitely-missing-file.mp4\"}", adminToken);
        assertThat(missingPath.status()).isEqualTo(400);
        assertThat(missingPath.body()).contains("找不到填写的本机路径");

        Path movieFile = SOURCES.resolve("validation-only.mp4");
        Files.write(movieFile, fixture);
        Reply tvWithFile = send("POST", "/api/v1/admin/media/videos",
                "{\"type\":\"tv\",\"title\":\"错路径\",\"sourcePath\":\"" + escapeJson(movieFile.toString()) + "\"}", adminToken);
        assertThat(tvWithFile.status()).isEqualTo(400);
        assertThat(tvWithFile.body()).contains("文件夹");

        Reply unknownGenre = send("POST", "/api/v1/admin/media/videos",
                "{\"type\":\"movie\",\"title\":\"错题材\",\"slug\":\"genre-check\",\"genres\":[\"not-a-genre\"],\"sourcePath\":\""
                        + escapeJson(movieFile.toString()) + "\"}", adminToken);
        assertThat(unknownGenre.status()).isEqualTo(400);
        assertThat(unknownGenre.body()).contains("不存在的题材");

        Reply badNovel = uploadMultipart(adminToken, "/api/v1/admin/media/novels", "not a novel".getBytes(StandardCharsets.UTF_8),
                "program.exe", "application/octet-stream");
        assertThat(badNovel.status()).isEqualTo(400);
        assertThat(badNovel.body()).contains("仅支持 EPUB、TXT、AZW3、PDF");
    }

    @Test
    void adminCanImportMovieAndTvWithRemuxSubtitlesAndArtwork() throws Exception {
        Reply registered = register("media_admin");
        String token = tokenOf(registered.body());
        promote("media_admin");
        byte[] fixture = fixtureBytes();

        Path movieDir = SOURCES.resolve("movie");
        Files.createDirectories(movieDir);
        Path movieSource = movieDir.resolve("Sample.Movie.2026.mp4");
        Files.write(movieSource, fixture);
        Files.writeString(movieDir.resolve("Sample.Movie.2026.chs.srt"), """
                1
                00:00:00,100 --> 00:00:00,900
                你好，月海

                """, StandardCharsets.UTF_8);
        Files.writeString(movieDir.resolve("Sample.Movie.2026.eng.srt"), """
                1
                00:00:00,100 --> 00:00:00,900
                Hello, Lunar Sea

                """, StandardCharsets.UTF_8);
        String bilingual = "1\r\n00:00:00,100 --> 00:00:00,900\r\n你好\r\nHello\r\n\r\n";
        byte[] utf16 = new byte[2 + bilingual.getBytes(StandardCharsets.UTF_16LE).length];
        utf16[0] = (byte) 0xFF;
        utf16[1] = (byte) 0xFE;
        System.arraycopy(bilingual.getBytes(StandardCharsets.UTF_16LE), 0, utf16, 2, utf16.length - 2);
        Files.write(movieDir.resolve("Sample.Movie.2026.chs&eng.srt"), utf16);

        String movieJson = "{\"type\":\"movie\",\"title\":\"测试电影\",\"originalTitle\":\"Sample Movie\","
                + "\"slug\":\"admin-test-movie\",\"releaseYear\":2026,\"region\":\"测试地区\",\"creator\":\"导演甲\","
                + "\"status\":\"completed\",\"genres\":[\"drama\",\"healing\"],"
                + "\"metadata\":{\"language\":\"汉语普通话\",\"cast\":\"演员甲 / 演员乙\"},"
                + "\"sourcePath\":\"" + escapeJson(movieSource.toString()) + "\"}";
        Reply movieReply = send("POST", "/api/v1/admin/media/videos", movieJson, token);
        assertThat(movieReply.status()).isEqualTo(201);
        assertThat(movieReply.body())
                .contains("\"slug\":\"admin-test-movie\"")
                .contains("\"episodeCount\":1")
                .contains("\"videoCount\":1")
                .contains("\"subtitleCount\":3");

        Reply workReply = send("GET", "/api/v1/works/admin-test-movie", null, null);
        assertThat(workReply.status()).isEqualTo(200);
        assertThat(workReply.body())
                .contains("\"title\":\"测试电影\"")
                .contains("\"type\":\"movie\"")
                .contains("\"coverUrl\":\"/api/v1/playback/work-cover/admin-test-movie\"")
                .contains("\"language\":\"汉语普通话\"")
                .contains("\"runtimeMinutes\":1")
                .contains("\"name\":\"剧情\"")
                .contains("\"name\":\"治愈\"");
        assertThat(workReply.body()).doesNotContain(SOURCES.toString()).doesNotContain("Sample.Movie.2026.mp4");

        Reply playback = send("GET", "/api/v1/works/admin-test-movie/playback", null, null);
        assertThat(playback.status()).isEqualTo(200);
        assertThat(playback.body())
                .contains("\"title\":\"测试电影\"")
                .contains("\"label\":\"1080P H.264\"")
                .contains("\"videoCodec\":\"h264\"")
                .contains("\"audioCodec\":\"aac\"")
                .contains("\"label\":\"简体中文\",\"language\":\"zh-Hans\",\"defaultTrack\":true")
                .contains("\"label\":\"简英双语\",\"language\":\"zh-en\",\"defaultTrack\":false")
                .contains("\"label\":\"English\",\"language\":\"en\",\"defaultTrack\":false")
                .contains("\"thumbnailUrl\":\"/api/v1/playback/episodes/admin-test-movie/1/1/thumbnail\"");
        assertThat(playback.body()).doesNotContain("library/movie").doesNotContain("Sample.Movie");

        Path derivative = MEDIA_ROOT.resolve("library/movie/admin-test-movie/s01e01/video.mp4");
        assertThat(derivative).exists();
        assertThat(Files.size(derivative)).isGreaterThan(1000L);
        assertThat(Files.readAllBytes(movieSource)).isEqualTo(fixture);

        HttpResponse<byte[]> cover = sendBytes("GET", "/api/v1/playback/work-cover/admin-test-movie", null);
        assertThat(cover.statusCode()).isEqualTo(200);
        assertThat(cover.headers().firstValue("content-type")).hasValue("image/jpeg");
        assertThat(cover.body().length).isGreaterThan(1000);
        HttpResponse<byte[]> thumb = sendBytes("GET", "/api/v1/playback/episodes/admin-test-movie/1/1/thumbnail", null);
        assertThat(thumb.statusCode()).isEqualTo(200);
        assertThat(thumb.headers().firstValue("content-type")).hasValue("image/jpeg");

        Matcher videoId = VIDEO_ID_PATTERN.matcher(playback.body());
        assertThat(videoId.find()).isTrue();
        HttpResponse<byte[]> range = sendBytes("GET", "/api/v1/playback/videos/" + videoId.group(1) + "/stream", "bytes=0-99");
        assertThat(range.statusCode()).isEqualTo(206);
        assertThat(range.body()).hasSize(100);
        long derivativeSize = Files.size(derivative);
        assertThat(range.headers().firstValue("Content-Range")).hasValueSatisfying(value -> assertThat(value).endsWith("/" + derivativeSize));

        // Three subtitle rows: zh-Hans default, zh-en and en. The UTF-16 bilingual file was normalized to UTF-8.
        Long subtitleId = jdbcTemplate.queryForObject("""
                select s.id from episode_subtitles s
                join work_episodes e on e.id = s.episode_id
                where e.work_id = (select id from works where slug='admin-test-movie') and s.language='zh-Hans'
                """, Long.class);
        Reply vtt = send("GET", "/api/v1/playback/subtitles/" + subtitleId + "/vtt", null, null);
        assertThat(vtt.status()).isEqualTo(200);
        assertThat(vtt.body()).startsWith("WEBVTT").contains("你好，月海");

        // TV folder: two completed episodes + one unfinished download that must be ignored.
        Path tvDir = SOURCES.resolve("tv-show");
        Files.createDirectories(tvDir);
        Files.write(tvDir.resolve("Test.Show.S01E02.mp4"), fixture);
        Files.write(tvDir.resolve("Test.Show.S01E01.mp4"), fixture);
        Files.write(tvDir.resolve("Test.Show.S01E03.mkv.qkdownloading"), new byte[0]);
        String tvJson = "{\"type\":\"tv\",\"title\":\"测试电视剧\",\"slug\":\"admin-test-tv\",\"releaseYear\":2026,"
                + "\"status\":\"ongoing\",\"genres\":[\"comedy\"],\"sourcePath\":\"" + escapeJson(tvDir.toString()) + "\"}";
        Reply tvReply = send("POST", "/api/v1/admin/media/videos", tvJson, token);
        assertThat(tvReply.status()).isEqualTo(201);
        assertThat(tvReply.body())
                .contains("\"slug\":\"admin-test-tv\"")
                .contains("\"episodeCount\":2")
                .contains("\"videoCount\":2")
                .contains("\"已忽略 1 个未完成下载文件");
        Reply tvPlayback = send("GET", "/api/v1/works/admin-test-tv/playback", null, null);
        assertThat(tvPlayback.status()).isEqualTo(200);
        assertThat(tvPlayback.body())
                .contains("\"seasonNumber\":1")
                .contains("\"episodeNumber\":1")
                .contains("\"episodeNumber\":2")
                .contains("\"title\":\"第 1 集\"")
                .contains("\"title\":\"第 2 集\"");
        assertThat(jdbcTemplate.queryForObject(
                "select metadata->>'episodes' from works where slug='admin-test-tv'", String.class)).isEqualTo("2");
        assertThat(MEDIA_ROOT.resolve("library/tv/admin-test-tv/s01e02/video.mp4")).exists();
        assertThat(MEDIA_ROOT.resolve("covers/admin-test-tv.jpg")).exists();
        assertThat(MEDIA_ROOT.resolve("thumbnails/admin-test-tv/s01e01.jpg")).exists();
    }

    @Test
    void adminCanUploadNovelAndSeeItOnReadingShelf() throws Exception {
        Reply registered = register("novel_admin");
        String token = tokenOf(registered.body());
        promote("novel_admin");
        String novel = """
                月海测试小说

                作者：测试作者

                第一章 启程
                这是第一章的正文。海风吹过灯塔，故事从这里开始。

                第二章 归途
                这是第二章的正文。船帆升起，旅人终于回到了岸边。
                """;
        Reply uploaded = uploadMultipart(token, "/api/v1/admin/media/novels",
                novel.getBytes(StandardCharsets.UTF_8), "Lantern.Test.Novel.txt", "text/plain");
        assertThat(uploaded.status()).isEqualTo(201);
        assertThat(uploaded.body())
                .contains("\"sourceFormat\":\"txt\"")
                .contains("\"chapterCount\":2");
        String slug = firstGroup(SLUG_PATTERN, uploaded.body());
        Reply detail = send("GET", "/api/v1/reading/books/" + slug, null, null);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body()).contains("\"chapterCount\":2").contains("\"chapterNumber\":1").contains("\"chapterNumber\":2");
        Reply chapter = send("GET", "/api/v1/reading/books/" + slug + "/chapters/1", null, null);
        assertThat(chapter.status()).isEqualTo(200);
        assertThat(chapter.body()).contains("第一章").contains("海风吹过灯塔");
        HttpResponse<byte[]> coverBytes = sendBytes("GET", "/api/v1/reading/books/" + slug + "/cover", null);
        assertThat(coverBytes.statusCode()).isEqualTo(200);
        assertThat(coverBytes.body().length).isGreaterThan(1000);
        try (Stream<Path> uploads = Files.walk(MEDIA_ROOT.resolve("novel-uploads"))) {
            assertThat(uploads.filter(Files::isRegularFile)
                    .anyMatch(path -> path.getFileName().toString().equals("Lantern.Test.Novel.txt"))).isTrue();
        }
        String coverPath = jdbcTemplate.queryForObject("select cover_path from books where slug = ?", String.class, slug);
        assertThat(coverPath).isNotBlank();
        assertThat(MEDIA_ROOT.resolve(coverPath)).exists();
    }

    private void promote(String username) {
        assertThat(jdbcTemplate.update("update users set role = 'ADMIN' where username = ?", username)).isEqualTo(1);
    }

    private Reply register(String username) throws Exception {
        String payload = "{\"email\":\"" + username + "@example.com\",\"username\":\"" + username
                + "\",\"displayName\":\"Media Tester\",\"password\":\"lunar1234\"}";
        Reply reply = send("POST", "/api/v1/auth/register", payload, null);
        assertThat(reply.status()).isEqualTo(200);
        return reply;
    }

    private byte[] fixtureBytes() {
        try (InputStream input = MediaAdminIntegrationTest.class.getResourceAsStream("/media-admin/sample.mp4")) {
            assertThat(input).isNotNull();
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private Reply send(String method, String path, String json, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        builder.header("Accept", "application/json");
        if (json != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<byte[]> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        return new Reply(response.statusCode(), new String(response.body(), StandardCharsets.UTF_8));
    }

    private Reply uploadMultipart(String token, String path, byte[] bytes, String filename, String contentType) throws Exception {
        String boundary = "----LunarSeaMedia" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + filename + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(bytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<byte[]> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        return new Reply(response.statusCode(), new String(response.body(), StandardCharsets.UTF_8));
    }

    private HttpResponse<byte[]> sendBytes(String method, String path, String range) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).method(method, HttpRequest.BodyPublishers.noBody());
        if (range != null) {
            builder.header("Range", range);
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private String tokenOf(String body) {
        return firstGroup(TOKEN_PATTERN, body);
    }

    private String firstGroup(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private record Reply(int status, String body) {
    }
}
