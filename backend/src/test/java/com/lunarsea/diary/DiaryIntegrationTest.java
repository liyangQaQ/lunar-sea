package com.lunarsea.diary;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DiaryIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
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

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @Test
    void diaryIsPrivateToAdminsAndRequiresTheImportSwitch() throws Exception {
        Reply registered = register("diary.reader@example.com", "diary_reader", "日记读者");
        assertThat(registered.status()).isEqualTo(200);
        assertThat(registered.body()).contains("\"diaryImportEnabled\":false");
        String token = tokenOf(registered.body());

        Reply deniedList = send("GET", "/api/v1/diary", null, token);
        assertThat(deniedList.status()).isEqualTo(403);
        assertThat(deniedList.body()).contains("日记仅限个人管理员账号使用");

        Reply deniedImport = send("POST", "/api/v1/diary/import", importBody(), token);
        assertThat(deniedImport.status()).isEqualTo(403);

        jdbcTemplate.update("update users set role = 'ADMIN' where username = ?", "diary_reader");

        Reply emptyList = send("GET", "/api/v1/diary", null, token);
        assertThat(emptyList.status()).isEqualTo(200);
        assertThat(emptyList.body()).contains("\"items\":[]");

        Reply disabledImport = send("POST", "/api/v1/diary/import", importBody(), token);
        assertThat(disabledImport.status()).isEqualTo(403);
        assertThat(disabledImport.body()).contains("请先在偏好设置中开启「允许导入日记」");

        Reply enabled = send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"diaryImportEnabled":true}}
                """, token);
        assertThat(enabled.status()).isEqualTo(200);
        assertThat(enabled.body()).contains("\"diaryImportEnabled\":true");

        Reply imported = send("POST", "/api/v1/diary/import", importBody(), token);
        assertThat(imported.status()).isEqualTo(200);
        assertThat(imported.body())
                .contains("\"imported\":2")
                .contains("\"skipped\":0")
                .contains("\"total\":2");

        Reply firstPage = send("GET", "/api/v1/diary?page=1&size=1", null, token);
        assertThat(firstPage.status()).isEqualTo(200);
        assertThat(firstPage.body())
                .contains("\"total\":2")
                .contains("\"size\":1")
                .contains("\"totalPages\":2")
                .contains("\"entryDate\":\"2026-12-25\"")
                .contains("\"title\":\"圣诞夜\"")
                .contains("\"content\":\"今晚的月亮很亮。\"")
                .contains("\"sourceName\":\"2026-12-25.md\"");

        Reply duplicate = send("POST", "/api/v1/diary/import", importBody(), token);
        assertThat(duplicate.status()).isEqualTo(200);
        assertThat(duplicate.body())
                .contains("\"imported\":0")
                .contains("\"skipped\":2");

        Reply invalid = send("POST", "/api/v1/diary/import", """
                {"entries":[{"entryDate":"2026-12-25","title":"空内容","content":"   ","sourceName":"bad.txt"}]}
                """, token);
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.body()).contains("日记内容不能为空");

        Reply disabledAgain = send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"diaryImportEnabled":false}}
                """, token);
        assertThat(disabledAgain.status()).isEqualTo(200);
        Reply blockedImport = send("POST", "/api/v1/diary/import", importBody(), token);
        assertThat(blockedImport.status()).isEqualTo(403);
        Reply stillVisible = send("GET", "/api/v1/diary", null, token);
        assertThat(stillVisible.status()).isEqualTo(200);
        assertThat(stillVisible.body()).contains("\"title\":\"圣诞夜\"");
    }

    @Test
    void diaryEntriesStayIsolatedBetweenAdminAccounts() throws Exception {
        Reply owner = register("diary.owner@example.com", "diary_owner", "日记主人");
        String ownerToken = tokenOf(owner.body());
        jdbcTemplate.update("update users set role = 'ADMIN' where username = ?", "diary_owner");
        send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"diaryImportEnabled":true}}
                """, ownerToken);
        assertThat(send("POST", "/api/v1/diary/import", importBody(), ownerToken).status()).isEqualTo(200);

        Reply other = register("diary.other@example.com", "diary_other", "其他管理员");
        String otherToken = tokenOf(other.body());
        jdbcTemplate.update("update users set role = 'ADMIN' where username = ?", "diary_other");
        send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"diaryImportEnabled":true}}
                """, otherToken);

        Reply otherList = send("GET", "/api/v1/diary", null, otherToken);
        assertThat(otherList.status()).isEqualTo(200);
        assertThat(otherList.body()).contains("\"items\":[]").doesNotContain("圣诞夜");
    }

    @Test
    void v15DiarySchemaIsInstalled() {
        assertThat(jdbcTemplate.queryForObject(
                "select to_regclass('public.diary_entries') is not null", Boolean.class)).isTrue();
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from pg_constraint
                where conname = 'diary_entries_user_hash_unique'
                """, Integer.class)).isEqualTo(1);
    }

    private String importBody() {
        return """
                {"entries":[
                  {"entryDate":"2026-12-25","title":"圣诞夜","content":"今晚的月亮很亮。","sourceName":"2026-12-25.md"},
                  {"entryDate":"2026-12-24","title":"平安夜","content":"和朋友吃了一顿很慢的晚饭。","sourceName":"2026-12-24.txt"}
                ]}
                """;
    }

    private Reply register(String email, String username, String displayName) throws Exception {
        return send("POST", "/api/v1/auth/register", """
                {"email":"%s","username":"%s","displayName":"%s","password":"lunar1234"}
                """.formatted(email, username, displayName), null);
    }

    private Reply send(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        HttpResponse<String> response =
                HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Reply(response.statusCode(), response.body());
    }

    private String tokenOf(String body) {
        Matcher matcher = TOKEN_PATTERN.matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private record Reply(int status, String body) {
    }
}
