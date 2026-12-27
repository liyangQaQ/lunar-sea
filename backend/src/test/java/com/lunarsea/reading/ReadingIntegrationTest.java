package com.lunarsea.reading;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReadingIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final byte[] COVER_BYTES = new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x00, 0x01};
    private static final Path MEDIA_ROOT = createMediaRoot();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.media.root", () -> MEDIA_ROOT.toString());
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clearReadingData() {
        // Test methods share one application context; start each one with an
        // empty shelf so catalogue counts are deterministic.
        jdbcTemplate.update("delete from books");
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to start embedded PostgreSQL", exception);
        }
    }

    private static Path createMediaRoot() {
        try {
            Path root = Files.createTempDirectory("lunar-sea-reading-media");
            Files.createDirectories(root.resolve("fixtures"));
            Files.write(root.resolve("fixtures/reading-cover.jpg"), COVER_BYTES);
            return root;
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to create test media directory", exception);
        }
    }

    @AfterAll
    static void shutdown() throws IOException {
        POSTGRES.close();
        if (Files.exists(MEDIA_ROOT)) {
            try (Stream<Path> paths = Files.walk(MEDIA_ROOT)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best effort cleanup of the temporary directory.
                    }
                });
            }
        }
    }

    @Test
    void catalogSearchDetailAndCoverExposeReadingMetadataWithoutPaths() throws Exception {
        long alphaId = insertBook(
                "reading-alpha", "星海拾遗", "林测试", "scifi", "fixtures/reading-cover.jpg",
                "secret-source.epub", true, 1, 3, 6000, 15);
        long betaId = insertBook(
                "reading-beta", "城南食记", "陈测试", "growth", null,
                "hidden-source.txt", false, 2, 1, 1200, 3);
        insertChapter(alphaId, 1, "第一章 起航", "<p>星海的第一行。</p>", 1000);
        insertChapter(alphaId, 2, "第二章 远行", "<p>星海的第二行。</p>", 2000);
        insertChapter(alphaId, 3, "第三章 归途", "<p>星海的第三行。</p>", 3000);
        insertChapter(betaId, 1, "第一章 城南", "<p>城南的清晨。</p>", 1200);

        Reply catalog = send("GET", "/api/v1/reading/books", null, null);
        assertThat(catalog.status()).isEqualTo(200);
        assertThat(catalog.body())
                .contains("\"total\":2")
                .contains("\"title\":\"星海拾遗\"")
                .contains("\"categoryLabel\":\"科幻\"")
                .contains("\"title\":\"城南食记\"")
                .doesNotContain("secret-source.epub", "hidden-source.txt", "reading-cover.jpg",
                        "\"sourceFilename\"", "\"coverPath\"");

        Reply search = send("GET", "/api/v1/reading/books?q=星海", null, null);
        assertThat(search.status()).isEqualTo(200);
        assertThat(search.body()).contains("\"total\":1").contains("reading-alpha").doesNotContain("reading-beta");

        Reply byAuthor = send("GET", "/api/v1/reading/books?q=%E9%99%88%E6%B5%8B%E8%AF%95", null, null);
        assertThat(byAuthor.status()).isEqualTo(200);
        assertThat(byAuthor.body()).contains("\"total\":1").contains("reading-beta");

        Reply category = send("GET", "/api/v1/reading/books?category=scifi", null, null);
        assertThat(category.status()).isEqualTo(200);
        assertThat(category.body())
                .contains("\"total\":1")
                .contains("\"slug\":\"scifi\",\"label\":\"科幻\",\"count\":1")
                .contains("\"slug\":\"growth\",\"label\":\"成长\",\"count\":1")
                .contains("\"slug\":\"literature\",\"label\":\"文学\",\"count\":0");

        Reply sorted = send("GET", "/api/v1/reading/books?sort=title", null, null);
        assertThat(sorted.status()).isEqualTo(200);
        // "城" sorts before "星" under the Chinese collator.
        assertThat(sorted.body().indexOf("reading-beta"))
                .isLessThan(sorted.body().indexOf("reading-alpha"));

        Reply detail = send("GET", "/api/v1/reading/books/reading-alpha", null, null);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body())
                .contains("\"chapterCount\":3")
                .contains("\"chapters\":[")
                .contains("\"chapterNumber\":1,\"title\":\"第一章 起航\",\"characterCount\":1000")
                .contains("\"chapterNumber\":3,\"title\":\"第三章 归途\"")
                .doesNotContain("fixtures/reading-cover.jpg", "secret-source.epub");

        Reply missing = send("GET", "/api/v1/reading/books/not-on-the-shelf", null, null);
        assertThat(missing.status()).isEqualTo(404);

        HttpResponse<byte[]> cover = sendBytes("GET", "/api/v1/reading/books/reading-alpha/cover");
        assertThat(cover.statusCode()).isEqualTo(200);
        assertThat(cover.headers().firstValue("Content-Type")).contains("image/jpeg");
        assertThat(cover.headers().firstValue("Cache-Control"))
                .hasValueSatisfying(value -> assertThat(value).contains("max-age=604800"));
        assertThat(cover.body()).isEqualTo(COVER_BYTES);

        Reply missingCover = send("GET", "/api/v1/reading/books/reading-beta/cover", null, null);
        assertThat(missingCover.status()).isEqualTo(404);
    }

    @Test
    void chapterContentHasNeighboursAndInvalidNumbersReturnNotFound() throws Exception {
        long bookId = insertBook(
                "reading-chapters", "章节测试", "测试作者", "literature", null,
                "chapters.epub", false, 1, 2, 3000, 8);
        insertChapter(bookId, 1, "第一章 开始", "<p>第一段。</p>\n<p>第二段。</p>", 1000);
        insertChapter(bookId, 2, "第二章 继续", "<p>结束前的最后一段。</p>", 2000);

        Reply first = send("GET", "/api/v1/reading/books/reading-chapters/chapters/1", null, null);
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body())
                .contains("\"bookSlug\":\"reading-chapters\"")
                .contains("\"chapterNumber\":1")
                .contains("\"chapterTitle\":\"第一章 开始\"")
                .contains("\"previousChapter\":null")
                .contains("\"nextChapter\":2")
                .contains("\"totalChapters\":2")
                .contains("<p>第一段。</p>\\n<p>第二段。</p>");

        Reply second = send("GET", "/api/v1/reading/books/reading-chapters/chapters/2", null, null);
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.body())
                .contains("\"previousChapter\":1")
                .contains("\"nextChapter\":null")
                .contains("第二章 继续");

        assertThat(send("GET", "/api/v1/reading/books/reading-chapters/chapters/0", null, null).status())
                .isEqualTo(404);
        assertThat(send("GET", "/api/v1/reading/books/reading-chapters/chapters/3", null, null).status())
                .isEqualTo(404);
        assertThat(send("GET", "/api/v1/reading/books/no-such-book/chapters/1", null, null).status())
                .isEqualTo(404);
    }

    @Test
    void illustrationsAreServedFromTheMediaRootByContentHashName() throws Exception {
        long bookId = insertBook(
                "reading-illustrations", "插图书籍", "插图作者", "lightnovel", null,
                "illustrations.epub", false, 1, 2, 3000, 8);
        insertChapter(
                bookId, 1, "第一章 彩页",
                "<figure class=\"ln-plate\"><img src=\"/api/v1/reading/books/reading-illustrations/images/0123456789abcdef.webp\" alt=\"彩页\"></figure>",
                3000);
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0x10, 0, 0, 0, 'W', 'E', 'B', 'P'};
        Path illustrationDir = MEDIA_ROOT.resolve("books/illustrations/reading-illustrations");
        Files.createDirectories(illustrationDir);
        Files.write(illustrationDir.resolve("0123456789abcdef.webp"), webp);

        HttpResponse<byte[]> image = sendBytes(
                "GET", "/api/v1/reading/books/reading-illustrations/images/0123456789abcdef.webp");
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type")).contains("image/webp");
        assertThat(image.headers().firstValue("Cache-Control"))
                .hasValueSatisfying(value -> assertThat(value).contains("immutable"));
        assertThat(image.body()).isEqualTo(webp);

        assertThat(sendBytes(
                "GET", "/api/v1/reading/books/reading-illustrations/images/not-a-hash.webp").statusCode())
                .isEqualTo(404);
        assertThat(sendBytes(
                "GET", "/api/v1/reading/books/reading-illustrations/images/ffffffffffffffff.webp").statusCode())
                .isEqualTo(404);
        assertThat(sendBytes(
                "GET", "/api/v1/reading/books/no-such-book/images/0123456789abcdef.webp").statusCode())
                .isEqualTo(404);
    }

    @Test
    void progressNeedsLoginIsWeightedByChapterLengthAndIsPerUser() throws Exception {
        long alphaId = insertBook(
                "reading-progress", "进度测试", "进度作者", "fantasy", null,
                "progress.epub", false, 1, 3, 6000, 15);
        insertChapter(alphaId, 1, "第一章 起程", "<p>一</p>", 1000);
        insertChapter(alphaId, 2, "第二章 途中", "<p>二</p>", 2000);
        insertChapter(alphaId, 3, "第三章 尾声", "<p>三</p>", 3000);

        assertThat(send("GET", "/api/v1/account/reading/progress", null, null).status()).isEqualTo(401);
        String firstToken = register("reading.progress.one@example.com", "read_user_one");
        String secondToken = register("reading.progress.two@example.com", "read_user_two");

        Reply empty = send("GET", "/api/v1/account/reading/progress", null, firstToken);
        assertThat(empty.status()).isEqualTo(200);
        assertThat(empty.body()).contains("\"data\":[]");

        Reply saved = send("PUT", "/api/v1/account/reading/progress/reading-progress", """
                {"chapterNumber":1,"chapterProgress":0.5}
                """, firstToken);
        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.body())
                .contains("\"bookSlug\":\"reading-progress\"")
                .contains("\"chapterTitle\":\"第一章 起程\"")
                .contains("\"chapterProgress\":0.5")
                .contains("\"progressPercent\":8.33");

        Reply single = send("GET", "/api/v1/account/reading/progress/reading-progress", null, firstToken);
        assertThat(single.status()).isEqualTo(200);
        assertThat(single.body()).contains("\"progressPercent\":8.33");

        Reply list = send("GET", "/api/v1/account/reading/progress", null, firstToken);
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body()).contains("\"bookTitle\":\"进度测试\"").contains("\"chapterNumber\":1");

        Reply otherUser = send("GET", "/api/v1/account/reading/progress", null, secondToken);
        assertThat(otherUser.status()).isEqualTo(200);
        assertThat(otherUser.body()).contains("\"data\":[]");

        Reply finished = send("PUT", "/api/v1/account/reading/progress/reading-progress", """
                {"chapterNumber":3,"chapterProgress":1.0}
                """, firstToken);
        assertThat(finished.status()).isEqualTo(200);
        assertThat(finished.body())
                .contains("\"chapterNumber\":3")
                .contains("\"progressPercent\":100.0");

        Reply invalidFraction = send("PUT", "/api/v1/account/reading/progress/reading-progress", """
                {"chapterNumber":2,"chapterProgress":1.5}
                """, firstToken);
        assertThat(invalidFraction.status()).isEqualTo(400);

        Reply invalidChapter = send("PUT", "/api/v1/account/reading/progress/reading-progress", """
                {"chapterNumber":9,"chapterProgress":0.2}
                """, firstToken);
        assertThat(invalidChapter.status()).isEqualTo(404);

        Reply unknownBook = send("PUT", "/api/v1/account/reading/progress/no-such-book", """
                {"chapterNumber":1,"chapterProgress":0.2}
                """, firstToken);
        assertThat(unknownBook.status()).isEqualTo(404);
    }

    private long insertBook(
            String slug, String title, String author, String category, String coverPath,
            String sourceFilename, boolean featured, int sortOrder,
            int chapterCount, int characterCount, int readingMinutes
    ) {
        Long id = jdbcTemplate.queryForObject("""
                insert into books (
                    slug, title, author, description, category, cover_path, source_format,
                    source_filename, chapter_count, character_count, reading_minutes,
                    featured, sort_order
                ) values (?, ?, ?, '用于测试的书籍简介', ?, ?, 'epub', ?, ?, ?, ?, ?, ?)
                returning id
                """, Long.class, slug, title, author, category, coverPath, sourceFilename,
                chapterCount, characterCount, readingMinutes, featured, sortOrder);
        assertThat(id).isNotNull();
        return id;
    }

    private void insertChapter(long bookId, int number, String title, String html, int characterCount) {
        jdbcTemplate.update("""
                insert into book_chapters (book_id, chapter_number, title, content_html, character_count)
                values (?, ?, ?, ?, ?)
                """, bookId, number, title, html, characterCount);
    }

    private String register(String email, String username) throws Exception {
        Reply reply = send("POST", "/api/v1/auth/register", """
                {"email":"%s","username":"%s","displayName":"阅读测试","password":"lunar1234"}
                """.formatted(email, username), null);
        assertThat(reply.status()).isEqualTo(200);
        Matcher matcher = TOKEN_PATTERN.matcher(reply.body());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private Reply send(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        HttpResponse<String> response = HTTP.send(
                builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Reply(
                response.statusCode(),
                response.headers().firstValue("Content-Type").orElse(""),
                response.body()
        );
    }

    private HttpResponse<byte[]> sendBytes(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody())
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private record Reply(int status, String contentType, String body) {
    }
}
