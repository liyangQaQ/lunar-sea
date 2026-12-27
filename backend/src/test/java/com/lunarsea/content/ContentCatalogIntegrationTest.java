package com.lunarsea.content;

import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.content.dto.CategoryResponse;
import com.lunarsea.content.dto.GenreResponse;
import com.lunarsea.content.dto.HomeResponse;
import com.lunarsea.content.dto.WorkCardResponse;
import com.lunarsea.content.dto.WorkDetailResponse;
import com.lunarsea.content.service.ContentService;
import com.lunarsea.content.service.WorkQuery;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Boots the real Spring context against a throw-away PostgreSQL process.
 * This validates Flyway migrations, JSONB mapping, JPA queries and DTO mapping
 * without requiring Docker or a local database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ContentCatalogIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @Autowired
    private ContentService contentService;

    @LocalServerPort
    private int port;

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
    void homeReturnsSeededEditorialCollections() {
        HomeResponse home = contentService.getHome(6);

        assertThat(home.featured())
                .hasSize(5)
                .extracting(WorkCardResponse::slug)
                .startsWith("letters-from-the-tide");
        assertThat(home.ranking()).hasSize(5);
        assertThat(home.latest()).hasSize(6);
        assertThat(home.categories())
                .extracting(CategoryResponse::total)
                .containsExactly(6L, 6L, 6L, 6L);
        assertThat(home.categories())
                .extracting(CategoryResponse::type)
                .containsExactly("movie", "novel", "anime", "tv");
    }

    @Test
    void catalogFiltersSortsAndPaginates() {
        WorkCardResponse topMovie = contentService.search(
                new WorkQuery("movie", null, null, null, null, null, 1, 12, "rating")
        ).items().getFirst();
        assertThat(topMovie.slug()).isEqualTo("far-side-of-the-moon");
        assertThat(topMovie.statusLabel()).isEqualTo("已上映");
        assertThat(topMovie.genres()).extracting(GenreResponse::name).containsExactly("科幻", "悬疑");

        WorkCardResponse healingAnime = contentService.search(
                new WorkQuery("anime", "healing", null, null, null, null, 1, 12, "latest")
        ).items().getFirst();
        assertThat(healingAnime.type()).isEqualTo("anime");

        var keywordResult = contentService.search(
                new WorkQuery(null, null, null, "潮汐", null, null, 1, 12, "latest")
        );
        assertThat(keywordResult.total()).isEqualTo(2);
        assertThat(keywordResult.items())
                .extracting(WorkCardResponse::title)
                .containsExactlyInAnyOrder("潮汐来信", "潮汐诊所");

        var secondPage = contentService.search(
                new WorkQuery(null, null, null, null, null, null, 2, 5, "latest")
        );
        assertThat(secondPage.total()).isEqualTo(24);
        assertThat(secondPage.totalPages()).isEqualTo(5);
        assertThat(secondPage.page()).isEqualTo(2);
        assertThat(secondPage.items()).hasSize(5);

        var dramaMovies = contentService.search(
                new WorkQuery("movie", "drama", null, null, null, null, 1, 12, "latest")
        );
        assertThat(dramaMovies.items())
                .extracting(WorkCardResponse::slug)
                .containsExactlyInAnyOrder("letters-from-the-tide", "daylight-on-fire");

        var tvSeries = contentService.search(
                new WorkQuery("tv", null, null, null, null, null, 1, 12, "rating")
        );
        assertThat(tvSeries.total()).isEqualTo(6);
        assertThat(tvSeries.items().getFirst().slug()).isEqualTo("the-seventh-witness");
        assertThat(tvSeries.items().getFirst().typeLabel()).isEqualTo("电视剧");
        assertThat(tvSeries.items().getFirst().statusLabel()).isEqualTo("已完结");

        var withoutNovels = contentService.search(
                new WorkQuery(null, null, null, null, null, null, 1, 48, "latest", "novel")
        );
        assertThat(withoutNovels.total()).isEqualTo(18);
        assertThat(withoutNovels.items())
                .extracting(WorkCardResponse::type)
                .doesNotContain("novel");
    }

    @Test
    void detailExposesJsonbMetadataAndGenres() {
        WorkDetailResponse detail = contentService.getBySlug("letters-from-the-tide");

        assertThat(detail.title()).isEqualTo("潮汐来信");
        assertThat(detail.type()).isEqualTo("movie");
        assertThat(detail.typeLabel()).isEqualTo("电影");
        assertThat(detail.statusLabel()).isEqualTo("已上映");
        assertThat(detail.creator()).isEqualTo("林知夏");
        assertThat(detail.rating()).isEqualByComparingTo("8.7");
        assertThat(detail.coverUrl()).isEqualTo("/posters/letters-from-the-tide.svg");
        assertThat(detail.genres())
                .extracting(GenreResponse::slug)
                .containsExactly("drama", "romance");
        assertThat(detail.metadata())
                .containsEntry("runtimeMinutes", 118)
                .containsEntry("director", "林知夏")
                .containsEntry("cast", "周青 / 陈野 / 许照")
                .containsEntry("language", "汉语普通话");

        WorkDetailResponse tvDetail = contentService.getBySlug("the-tide-clinic");
        assertThat(tvDetail.type()).isEqualTo("tv");
        assertThat(tvDetail.typeLabel()).isEqualTo("电视剧");
        assertThat(tvDetail.statusLabel()).isEqualTo("更新中");
        assertThat(tvDetail.creator()).isEqualTo("温言");
        assertThat(tvDetail.metadata())
                .containsEntry("episodes", 24)
                .containsEntry("episodeMinutes", 45)
                .containsEntry("director", "温言")
                .containsEntry("network", "星潮卫视");
    }

    @Test
    void relatedWorksStayInTheSameMediaType() {
        List<WorkCardResponse> related = contentService.getRelated("letters-from-the-tide", 4);

        assertThat(related).hasSize(4);
        assertThat(related).allSatisfy(work -> {
            assertThat(work.type()).isEqualTo("movie");
            assertThat(work.slug()).isNotEqualTo("letters-from-the-tide");
        });
        assertThat(related.getFirst().slug()).isEqualTo("far-side-of-the-moon");
    }

    @Test
    void genresCanBeScopedByMediaType() {
        List<GenreResponse> genres = contentService.getGenres("anime");

        assertThat(genres)
                .extracting(GenreResponse::name)
                .contains("科幻", "奇幻", "治愈", "机甲")
                .doesNotContain("犯罪", "古装");
        assertThat(contentService.getGenres("tv"))
                .extracting(GenreResponse::name)
                .contains("犯罪", "古装", "家庭", "科幻")
                .doesNotContain("机甲", "恐怖");
        assertThat(contentService.getGenres(null)).hasSize(18);
    }

    @Test
    void httpEndpointsUseTheDocumentedEnvelopeAndErrorContract() throws Exception {
        HttpResponse<String> home = get("/api/v1/home?limit=6");
        assertThat(home.statusCode()).isEqualTo(200);
        assertThat(home.headers().firstValue("content-type")).hasValueSatisfying(value -> assertThat(value).contains("application/json"));
        assertThat(home.body())
                .contains("\"code\":0")
                .contains("\"message\":\"ok\"")
                .contains("\"featured\"")
                .contains("\"ranking\"")
                .contains("\"latest\"")
                .contains("\"categories\"")
                .contains("\"slug\":\"letters-from-the-tide\"");

        HttpResponse<String> filtered = get("/api/v1/works?type=anime&size=2&sort=rating");
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(filtered.body())
                .contains("\"total\":6")
                .contains("\"size\":2")
                .contains("\"totalPages\":3")
                .contains("\"slug\":\"train-of-starlight\"");

        HttpResponse<String> tvFiltered = get("/api/v1/works?type=tv&size=2&sort=rating");
        assertThat(tvFiltered.statusCode()).isEqualTo(200);
        assertThat(tvFiltered.body())
                .contains("\"total\":6")
                .contains("\"totalPages\":3")
                .contains("\"typeLabel\":\"电视剧\"")
                .contains("\"slug\":\"the-seventh-witness\"");

        HttpResponse<String> detail = get("/api/v1/works/letters-from-the-tide");
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.body())
                .contains("\"runtimeMinutes\":118")
                .contains("\"originalTitle\":\"Letters from the Tide\"")
                .contains("\"genres\":[{\"slug\":\"drama\",\"name\":\"剧情\"}");

        HttpResponse<String> genres = get("/api/v1/meta/genres?type=anime");
        assertThat(genres.statusCode()).isEqualTo(200);
        assertThat(genres.body()).contains("\"slug\":\"mecha\"").doesNotContain("\"slug\":\"crime\"");

        HttpResponse<String> badType = get("/api/v1/works?type=podcast");
        assertThat(badType.statusCode()).isEqualTo(400);
        assertThat(badType.body()).contains("\"code\":400").contains("不支持的内容类型");

        HttpResponse<String> missing = get("/api/v1/works/missing-story");
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(missing.body()).contains("\"code\":404").contains("没有找到这部作品");

        HttpResponse<String> health = get("/actuator/health");
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");

        HttpRequest preflight = HttpRequest.newBuilder(uri("/api/v1/works"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET")
                .build();
        HttpResponse<String> cors = HTTP.send(preflight, HttpResponse.BodyHandlers.ofString());
        assertThat(cors.statusCode()).isEqualTo(200);
        assertThat(cors.headers().firstValue("access-control-allow-origin")).contains("http://localhost:5173");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return HTTP.send(
                HttpRequest.newBuilder(uri(path)).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    @Test
    void invalidQueriesFailWithClearClientErrors() {
        assertThatThrownBy(() -> contentService.search(
                new WorkQuery("podcast", null, null, null, null, null, 1, 12, "latest")
        )).isInstanceOf(BadRequestException.class).hasMessageContaining("podcast");

        assertThatThrownBy(() -> contentService.search(
                new WorkQuery("manga", null, null, null, null, null, 1, 12, "latest")
        )).isInstanceOf(BadRequestException.class).hasMessageContaining("manga");

        assertThatThrownBy(() -> contentService.search(
                new WorkQuery(null, null, null, null, null, null, 0, 12, "latest")
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> contentService.search(
                new WorkQuery(null, null, null, null, null, null, 1, 12, "random")
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> contentService.getBySlug("missing-story"))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> contentService.getHome(0))
                .isInstanceOf(BadRequestException.class);
    }
}
