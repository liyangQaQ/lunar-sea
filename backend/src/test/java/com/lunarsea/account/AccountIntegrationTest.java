package com.lunarsea.account;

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
class AccountIntegrationTest {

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
    void registerAndLoginReturnUsableSessions() throws Exception {
        Reply registered = send("POST", "/api/v1/auth/register", """
                {"email":"Tide.User@Example.com","username":"tide_user","displayName":"潮汐旅人","password":"lunar1234"}
                """, null);
        assertThat(registered.status()).isEqualTo(200);
        assertThat(registered.body())
                .contains("\"code\":0")
                .contains("\"email\":\"tide.user@example.com\"")
                .contains("\"username\":\"tide_user\"")
                .contains("\"displayName\":\"潮汐旅人\"")
                .contains("\"favoriteTypes\":[]")
                .contains("\"weeklyDigest\":true")
                .contains("\"reduceMotion\":false");
        String firstToken = tokenOf(registered.body());

        Reply me = send("GET", "/api/v1/auth/me", null, firstToken);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body()).contains("\"email\":\"tide.user@example.com\"", "\"displayName\":\"潮汐旅人\"");

        Reply viaEmail = send("POST", "/api/v1/auth/login", """
                {"identifier":"tide.user@example.com","password":"lunar1234","rememberMe":true}
                """, null);
        assertThat(viaEmail.status()).isEqualTo(200);
        assertThat(viaEmail.body()).contains("\"expiresAt\"");

        Reply viaUsername = send("POST", "/api/v1/auth/login", """
                {"identifier":"tide_user","password":"lunar1234","rememberMe":false}
                """, null);
        assertThat(viaUsername.status()).isEqualTo(200);
        assertThat(viaUsername.body()).contains("\"token\"");

        Reply wrongPassword = send("POST", "/api/v1/auth/login", """
                {"identifier":"tide_user","password":"lunar9999","rememberMe":true}
                """, null);
        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(wrongPassword.body())
                .contains("\"code\":401")
                .contains("邮箱、用户名或密码不正确");

        Reply missingToken = send("GET", "/api/v1/auth/me", null, null);
        assertThat(missingToken.status()).isEqualTo(401);
        assertThat(missingToken.body()).contains("\"code\":401").contains("请先登录");

        Reply invalidToken = send("GET", "/api/v1/auth/me", null, "not-a-real-token");
        assertThat(invalidToken.status()).isEqualTo(401);
    }

    @Test
    void registrationRejectsInvalidAndDuplicateAccounts() throws Exception {
        Reply badEmail = send("POST", "/api/v1/auth/register", """
                {"email":"not-an-email","username":"bad_email","displayName":"坏邮箱","password":"lunar1234"}
                """, null);
        assertThat(badEmail.status()).isEqualTo(400);
        assertThat(badEmail.body()).contains("\"code\":400").contains("邮箱格式不正确");

        Reply shortPassword = send("POST", "/api/v1/auth/register", """
                {"email":"short.pass@example.com","username":"short_pass","displayName":"短密码","password":"short"}
                """, null);
        assertThat(shortPassword.status()).isEqualTo(400);
        assertThat(shortPassword.body()).contains("密码长度需在 8–72 位之间");

        Reply first = send("POST", "/api/v1/auth/register", """
                {"email":"duplicate@example.com","username":"duplicate_user","displayName":"重复用户","password":"lunar1234"}
                """, null);
        assertThat(first.status()).isEqualTo(200);

        Reply duplicateEmail = send("POST", "/api/v1/auth/register", """
                {"email":"DUPLICATE@example.com","username":"another_user","displayName":"重复邮箱","password":"lunar1234"}
                """, null);
        assertThat(duplicateEmail.status()).isEqualTo(409);
        assertThat(duplicateEmail.body()).contains("\"code\":409").contains("邮箱已经注册过了");

        Reply duplicateUsername = send("POST", "/api/v1/auth/register", """
                {"email":"another@example.com","username":"DUPLICATE_USER","displayName":"重复用户名","password":"lunar1234"}
                """, null);
        assertThat(duplicateUsername.status()).isEqualTo(409);
        assertThat(duplicateUsername.body()).contains("\"code\":409").contains("用户名已经被使用了");
    }

    @Test
    void profileAndPreferencesCanBeUpdated() throws Exception {
        Reply registered = register("profile.user@example.com", "profile_user", "资料用户");
        String token = tokenOf(registered.body());

        Reply profile = send("PUT", "/api/v1/account/profile", """
                {"displayName":"夜航管理员","username":"night_crew","bio":"在潮汐里整理故事。","avatarUrl":"data:image/png;base64,AAAA","avatarColor":"#0E7C86"}
                """, token);
        assertThat(profile.status()).isEqualTo(200);
        assertThat(profile.body())
                .contains("\"displayName\":\"夜航管理员\"")
                .contains("\"username\":\"night_crew\"")
                .contains("\"bio\":\"在潮汐里整理故事。\"")
                .contains("\"avatarUrl\":\"data:image/png;base64,AAAA\"")
                .contains("\"avatarColor\":\"#0e7c86\"");

        Reply preferences = send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"favoriteTypes":["movie","anime","movie"],"weeklyDigest":false,"releaseAlerts":false,"reduceMotion":true}}
                """, token);
        assertThat(preferences.status()).isEqualTo(200);
        assertThat(preferences.body())
                .contains("\"favoriteTypes\":[\"movie\",\"anime\"]")
                .contains("\"weeklyDigest\":false")
                .contains("\"releaseAlerts\":false")
                .contains("\"reduceMotion\":true");

        Reply me = send("GET", "/api/v1/auth/me", null, token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body())
                .contains("\"displayName\":\"夜航管理员\"")
                .contains("\"favoriteTypes\":[\"movie\",\"anime\"]");

        Reply invalidType = send("PUT", "/api/v1/account/preferences", """
                {"preferences":{"favoriteTypes":["podcast"]}}
                """, token);
        assertThat(invalidType.status()).isEqualTo(400);
        assertThat(invalidType.body()).contains("不支持的内容类型");

        Reply invalidAvatar = send("PUT", "/api/v1/account/profile", """
                {"displayName":"夜航管理员","username":"night_crew","bio":"","avatarUrl":"http://example.com/avatar.png","avatarColor":"#0e7c86"}
                """, token);
        assertThat(invalidAvatar.status()).isEqualTo(400);
        assertThat(invalidAvatar.body()).contains("头像必须是上传的图片或 https 地址");

        Reply duplicate = register("other.user@example.com", "other_user", "其他用户");
        assertThat(duplicate.status()).isEqualTo(200);
        Reply takeUsername = send("PUT", "/api/v1/account/profile", """
                {"displayName":"其他用户","username":"night_crew","bio":"","avatarUrl":"","avatarColor":"#2c69e8"}
                """, tokenOf(duplicate.body()));
        assertThat(takeUsername.status()).isEqualTo(409);
        assertThat(takeUsername.body()).contains("用户名已经被使用了");
    }

    @Test
    void avatarCanBeUpdatedWithoutOverwritingOtherProfileFields() throws Exception {
        Reply registered = register("avatar.only@example.com", "avatar_only", "头像用户");
        String token = tokenOf(registered.body());

        Reply profile = send("PUT", "/api/v1/account/profile", """
                {"displayName":"夜航管理员","username":"avatar_owner","bio":"在潮汐里整理故事。","avatarUrl":null,"avatarColor":"#2c69e8"}
                """, token);
        assertThat(profile.status()).isEqualTo(200);

        Reply avatar = send("PUT", "/api/v1/account/avatar", """
                {"avatarUrl":"data:image/png;base64,AAAA","avatarColor":"#0E7C86"}
                """, token);
        assertThat(avatar.status()).isEqualTo(200);
        assertThat(avatar.body())
                .contains("\"displayName\":\"夜航管理员\"")
                .contains("\"username\":\"avatar_owner\"")
                .contains("\"bio\":\"在潮汐里整理故事。\"")
                .contains("\"avatarUrl\":\"data:image/png;base64,AAAA\"")
                .contains("\"avatarColor\":\"#0e7c86\"");

        Reply me = send("GET", "/api/v1/auth/me", null, token);
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.body())
                .contains("\"displayName\":\"夜航管理员\"")
                .contains("\"avatarUrl\":\"data:image/png;base64,AAAA\"")
                .contains("\"avatarColor\":\"#0e7c86\"");

        Reply invalidAvatar = send("PUT", "/api/v1/account/avatar", """
                {"avatarUrl":"http://example.com/avatar.png","avatarColor":"#0e7c86"}
                """, token);
        assertThat(invalidAvatar.status()).isEqualTo(400);
        assertThat(invalidAvatar.body()).contains("头像必须是上传的图片或 https 地址");

        Reply invalidColor = send("PUT", "/api/v1/account/avatar", """
                {"avatarUrl":null,"avatarColor":"blue"}
                """, token);
        assertThat(invalidColor.status()).isEqualTo(400);
        assertThat(invalidColor.body()).contains("头像颜色格式不正确");

        Reply cleared = send("PUT", "/api/v1/account/avatar", """
                {"avatarUrl":null,"avatarColor":"#2c69e8"}
                """, token);
        assertThat(cleared.status()).isEqualTo(200);
        assertThat(cleared.body())
                .contains("\"avatarUrl\":null")
                .contains("\"displayName\":\"夜航管理员\"")
                .contains("\"bio\":\"在潮汐里整理故事。\"");
    }

    @Test
    void changingPasswordRevokesOtherSessions() throws Exception {
        Reply registered = register("password.user@example.com", "password_user", "密码用户");
        String firstToken = tokenOf(registered.body());
        Reply secondLogin = send("POST", "/api/v1/auth/login", """
                {"identifier":"password_user","password":"lunar1234","rememberMe":true}
                """, null);
        String secondToken = tokenOf(secondLogin.body());

        Reply wrongCurrent = send("POST", "/api/v1/account/password", """
                {"currentPassword":"wrong-password","newPassword":"lunar5678"}
                """, firstToken);
        assertThat(wrongCurrent.status()).isEqualTo(400);
        assertThat(wrongCurrent.body()).contains("当前密码不正确");

        Reply changed = send("POST", "/api/v1/account/password", """
                {"currentPassword":"lunar1234","newPassword":"lunar5678"}
                """, firstToken);
        assertThat(changed.status()).isEqualTo(200);

        assertThat(send("GET", "/api/v1/auth/me", null, firstToken).status()).isEqualTo(200);
        assertThat(send("GET", "/api/v1/auth/me", null, secondToken).status()).isEqualTo(401);

        Reply oldPassword = send("POST", "/api/v1/auth/login", """
                {"identifier":"password_user","password":"lunar1234","rememberMe":true}
                """, null);
        assertThat(oldPassword.status()).isEqualTo(401);

        Reply newPassword = send("POST", "/api/v1/auth/login", """
                {"identifier":"password_user","password":"lunar5678","rememberMe":true}
                """, null);
        assertThat(newPassword.status()).isEqualTo(200);
    }

    @Test
    void logoutRevokesTheCurrentToken() throws Exception {
        Reply registered = register("logout.user@example.com", "logout_user", "登出用户");
        String token = tokenOf(registered.body());

        assertThat(send("POST", "/api/v1/auth/logout", null, null).status()).isEqualTo(401);
        Reply logout = send("POST", "/api/v1/auth/logout", null, token);
        assertThat(logout.status()).isEqualTo(200);
        assertThat(logout.body()).contains("\"code\":0");
        assertThat(send("GET", "/api/v1/auth/me", null, token).status()).isEqualTo(401);
    }

    @Test
    void v7SearchAndFavoritesSchemaIsInstalled() {
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from pg_extension where extname = 'pg_trgm'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from pg_indexes
                where schemaname = 'public'
                  and indexname in ('idx_works_title_trgm', 'idx_works_original_title_trgm', 'idx_works_creator_trgm')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "select to_regclass('public.user_favorites') is not null", Boolean.class)).isTrue();
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from pg_constraint
                where conname in ('works_release_year_check', 'works_title_not_blank_check',
                                  'works_summary_not_blank_check', 'users_display_name_not_blank_check',
                                  'users_username_format_check', 'users_avatar_color_format_check',
                                  'users_preferences_object_check')
                """, Integer.class)).isEqualTo(7);
    }

    @Test
    void loginPurgesExpiredSessions() throws Exception {
        Reply registered = register("cleanup.user@example.com", "cleanup_user", "清理测试");
        assertThat(registered.status()).isEqualTo(200);
        Long userId = jdbcTemplate.queryForObject(
                "select id from users where username = ?", Long.class, "cleanup_user");

        jdbcTemplate.update(
                "update user_sessions set expires_at = now() - interval '1 day' where user_id = ?",
                userId);
        Reply login = send("POST", "/api/v1/auth/login", """
                {"identifier":"cleanup.user@example.com","password":"lunar1234","rememberMe":false}
                """, null);
        assertThat(login.status()).isEqualTo(200);

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from user_sessions where user_id = ? and expires_at < now()",
                Integer.class, userId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from user_sessions where user_id = ?", Integer.class, userId))
                .isEqualTo(1);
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
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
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
