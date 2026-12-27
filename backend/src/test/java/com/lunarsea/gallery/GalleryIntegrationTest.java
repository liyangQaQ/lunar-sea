package com.lunarsea.gallery;

import com.lunarsea.common.api.PageResponse;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.gallery.dto.GalleryCategoryResponse;
import com.lunarsea.gallery.dto.GalleryImageResponse;
import com.lunarsea.gallery.service.GalleryQuery;
import com.lunarsea.gallery.service.GalleryService;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GalleryIntegrationTest {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @Autowired
    private GalleryService galleryService;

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
    void galleryIsSeededWithFiveColourRoomsAndLocalPictures() {
        List<GalleryCategoryResponse> categories = galleryService.getCategories();

        assertThat(categories)
                .extracting(GalleryCategoryResponse::slug)
                .containsExactly("crimson", "amber", "verdant", "indigo", "mono");
        assertThat(categories)
                .extracting(GalleryCategoryResponse::label)
                .containsExactly("绯红", "琥珀", "青绿", "靛蓝", "墨白");
        assertThat(categories)
                .extracting(GalleryCategoryResponse::total)
                .containsExactly(345L, 156L, 49L, 220L, 211L);
        assertThat(categories.stream().mapToLong(GalleryCategoryResponse::total).sum()).isEqualTo(981L);

        PageResponse<GalleryImageResponse> firstPage = galleryService.search(
                new GalleryQuery(null, null, null, null, 1, 48, "curated")
        );
        assertThat(firstPage.total()).isEqualTo(981);
        assertThat(firstPage.totalPages()).isEqualTo(21);
        assertThat(firstPage.items()).hasSize(48);

        GalleryImageResponse first = firstPage.items().getFirst();
        assertThat(first.slug()).isEqualTo("post-1684550815593");
        assertThat(first.title()).isEqualTo("kg");
        assertThat(first.category().slug()).isEqualTo("crimson");
        assertThat(first.category().label()).isEqualTo("绯红");
        assertThat(first.orientation()).isEqualTo("portrait");
        assertThat(first.width()).isEqualTo(835);
        assertThat(first.height()).isEqualTo(1280);
        assertThat(first.imageUrl()).isEqualTo("/gallery/post-1684550815593.webp");
        assertThat(first.thumbnailUrl()).isEqualTo("/gallery/thumbs/post-1684550815593.webp");
        assertThat(first.sourceFile()).isEqualTo("kg_1684550815593.jpg");
        assertThat(first.sourceId()).isEqualTo("1684550815593");
        assertThat(first.sourcePage()).isEqualTo(1);
        assertThat(first.sourcePages()).isEqualTo(1);
        assertThat(first.fileSize()).isEqualTo(103863L);
        assertThat(first.fileFormat()).isEqualTo("JPEG");
        assertThat(first.author()).isEqualTo("未署名");
        assertThat(first.location()).isEqualTo("shaft");
        assertThat(first.year()).isEqualTo(2023);
        assertThat(first.createdAt()).hasToString("2023-05-20T02:46:54Z");
        assertThat(first.palette()).hasSize(5).allMatch(color -> color.matches("^#[0-9A-F]{6}$"));
        assertThat(first.tags()).containsExactly("竖幅", "JPEG");
        assertThat(first.featured()).isFalse();

        PageResponse<GalleryImageResponse> lastPage = galleryService.search(
                new GalleryQuery(null, null, null, null, 21, 48, "curated")
        );
        assertThat(lastPage.items()).hasSize(21);
        assertThat(lastPage.items().getFirst().slug()).isEqualTo("local-5ffd14bd77");
        assertThat(lastPage.items().getLast().slug()).isEqualTo("local-f9ec4e4172");

        PageResponse<GalleryImageResponse> secondPage = galleryService.search(
                new GalleryQuery(null, null, null, null, 2, 48, "curated")
        );
        assertThat(secondPage.items()).hasSize(48);
        assertThat(secondPage.items().getFirst().slug()).isEqualTo("post-120882257");
        assertThat(secondPage.items().getFirst().title()).isEqualTo("Wake up!!");
    }

    @Test
    void galleryFiltersByColourRoomShapeKeywordSourceAndFeaturedFlag() {
        PageResponse<GalleryImageResponse> crimson = galleryService.search(
                new GalleryQuery("crimson", null, null, null, 1, 48, "curated")
        );
        assertThat(crimson.total()).isEqualTo(345);
        assertThat(crimson.items()).allSatisfy(image -> assertThat(image.category().slug()).isEqualTo("crimson"));
        assertThat(crimson.items().getFirst().slug()).isEqualTo("post-1684550815593");

        PageResponse<GalleryImageResponse> portrait = galleryService.search(
                new GalleryQuery(null, "portrait", null, null, 1, 48, "curated")
        );
        assertThat(portrait.total()).isEqualTo(718);
        assertThat(portrait.items()).allSatisfy(image -> assertThat(image.height()).isGreaterThan(image.width()));

        PageResponse<GalleryImageResponse> landscape = galleryService.search(
                new GalleryQuery(null, "landscape", null, null, 1, 48, "curated")
        );
        assertThat(landscape.total()).isEqualTo(217);
        assertThat(landscape.items()).allSatisfy(image -> assertThat(image.width()).isGreaterThan(image.height()));

        PageResponse<GalleryImageResponse> square = galleryService.search(
                new GalleryQuery(null, "square", null, null, 1, 48, "curated")
        );
        assertThat(square.total()).isEqualTo(46);
        assertThat(square.items()).allSatisfy(image -> assertThat(image.width()).isEqualTo(image.height()));

        PageResponse<GalleryImageResponse> combined = galleryService.search(
                new GalleryQuery("indigo", "landscape", null, null, 1, 48, "curated")
        );
        assertThat(combined.total()).isEqualTo(48);
        assertThat(combined.items())
                .extracting(GalleryImageResponse::slug)
                .startsWith("post-120570326", "post-120269913", "post-119687839");
        assertThat(combined.items()).allSatisfy(image -> {
            assertThat(image.category().slug()).isEqualTo("indigo");
            assertThat(image.width()).isGreaterThan(image.height());
        });

        PageResponse<GalleryImageResponse> byOriginalTitle = galleryService.search(
                new GalleryQuery(null, null, "スズラン", null, 1, 48, "curated")
        );
        assertThat(byOriginalTitle.total()).isEqualTo(10);
        assertThat(byOriginalTitle.items())
                .extracting(GalleryImageResponse::slug)
                .containsExactly(
                        "post-119349060", "post-118448751", "post-117689587-p2", "post-117689587-p1",
                        "post-116077903", "post-101167191-p1", "post-111552465", "post-110846535",
                        "post-98701929", "post-106763502"
                );

        PageResponse<GalleryImageResponse> bySourceFile = galleryService.search(
                new GalleryQuery(null, null, "1709094406581.gif", null, 1, 48, "curated")
        );
        assertThat(bySourceFile.total()).isEqualTo(1);
        GalleryImageResponse animation = bySourceFile.items().getFirst();
        assertThat(animation.slug()).isEqualTo("local-2a037375ac");
        assertThat(animation.fileFormat()).isEqualTo("GIF");
        assertThat(animation.sourceId()).isNull();
        assertThat(animation.tags()).contains("动图");

        PageResponse<GalleryImageResponse> bySourceId = galleryService.search(
                new GalleryQuery(null, null, "114478166", null, 1, 48, "curated")
        );
        assertThat(bySourceId.total()).isEqualTo(3);
        assertThat(bySourceId.items())
                .extracting(GalleryImageResponse::slug)
                .containsExactly("post-114478166-p1", "post-114478166-p2", "post-114478166-p3");
        assertThat(bySourceId.items()).allSatisfy(image -> {
            assertThat(image.sourceId()).isEqualTo("114478166");
            assertThat(image.sourcePages()).isEqualTo(3);
        });

        PageResponse<GalleryImageResponse> featured = galleryService.search(
                new GalleryQuery(null, null, null, true, 1, 12, "curated")
        );
        assertThat(featured.total()).isEqualTo(3);
        assertThat(featured.items()).allMatch(GalleryImageResponse::featured);
        assertThat(featured.items())
                .extracting(GalleryImageResponse::slug)
                .containsExactly("post-119301060", "post-108539003", "post-5290131");
        assertThat(featured.items())
                .extracting(GalleryImageResponse::orientation)
                .containsExactly("square", "portrait", "landscape");

        PageResponse<GalleryImageResponse> noMatch = galleryService.search(
                new GalleryQuery(null, null, "不存在的画作", null, 1, 12, "curated")
        );
        assertThat(noMatch.total()).isZero();
        assertThat(noMatch.totalPages()).isZero();
        assertThat(noMatch.items()).isEmpty();
    }

    @Test
    void gallerySupportsLatestAndTitleSortsAndDetailLookup() {
        PageResponse<GalleryImageResponse> latest = galleryService.search(
                new GalleryQuery(null, null, null, null, 1, 3, "latest")
        );
        assertThat(latest.items()).extracting(GalleryImageResponse::slug).containsExactly(
                "local-16ecddeab5", "local-49d284fdc5", "local-4317383528"
        );
        List<GalleryImageResponse> newest = galleryService.search(
                new GalleryQuery(null, null, null, null, 1, 48, "latest")
        ).items();
        for (int index = 1; index < newest.size(); index++) {
            assertThat(newest.get(index - 1).createdAt()).isAfterOrEqualTo(newest.get(index).createdAt());
        }

        PageResponse<GalleryImageResponse> byTitle = galleryService.search(
                new GalleryQuery("mono", null, null, null, 1, 48, "title")
        );
        assertThat(byTitle.total()).isEqualTo(211);
        assertThat(byTitle.items()).hasSize(48);
        assertThat(byTitle.items()).allSatisfy(image -> assertThat(image.category().slug()).isEqualTo("mono"));

        GalleryImageResponse detail = galleryService.getBySlug("post-114478166-p2");
        assertThat(detail.title()).isEqualTo("フェルン");
        assertThat(detail.subtitle()).isEqualTo("SHAFT · No. 114478166 · 02/03");
        assertThat(detail.category().slug()).isEqualTo("indigo");
        assertThat(detail.category().label()).isEqualTo("靛蓝");
        assertThat(detail.width()).isEqualTo(1400);
        assertThat(detail.height()).isEqualTo(2173);
        assertThat(detail.sourceFile()).isEqualTo("フェルン_114478166_p2.png");
        assertThat(detail.sourceId()).isEqualTo("114478166");
        assertThat(detail.sourcePage()).isEqualTo(2);
        assertThat(detail.sourcePages()).isEqualTo(3);
        assertThat(detail.fileFormat()).isEqualTo("PNG");
        assertThat(detail.fileSize()).isEqualTo(2608108L);
        assertThat(detail.tags()).containsExactly("竖幅", "PNG", "组图 2/3");
        assertThat(detail.description()).contains("同一投稿的第 2 幅，共 3 幅").contains("フェルン_114478166_p2.png");
        assertThat(detail.location()).isEqualTo("shaft");
        assertThat(detail.year()).isEqualTo(2024);
        assertThat(detail.thumbnailUrl()).isEqualTo("/gallery/thumbs/post-114478166-p2.webp");
    }

    @Test
    void invalidGalleryQueriesFailWithClearClientErrors() {
        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery("attic", null, null, null, 1, 12, "curated")
        )).isInstanceOf(BadRequestException.class).hasMessageContaining("attic");

        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery(null, "panorama", null, null, 1, 12, "curated")
        )).isInstanceOf(BadRequestException.class).hasMessageContaining("panorama");

        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery(null, null, null, null, 0, 12, "curated")
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery(null, null, null, null, 1, 49, "curated")
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery(null, null, null, null, 1, 12, "random")
        )).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> galleryService.search(
                new GalleryQuery(null, null, "x".repeat(81), null, 1, 12, "curated")
        )).isInstanceOf(BadRequestException.class).hasMessageContaining("80");

        assertThatThrownBy(() -> galleryService.getBySlug("missing-picture"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("没有找到这幅作品");
    }

    @Test
    void galleryHttpEndpointsUseTheDocumentedEnvelopeAndErrorContract() throws Exception {
        HttpResponse<String> response = get("/api/v1/gallery/categories");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type"))
                .hasValueSatisfying(value -> assertThat(value).contains("application/json"));
        assertThat(response.body())
                .contains("\"code\":0")
                .contains("\"message\":\"ok\"")
                .contains("\"slug\":\"crimson\"")
                .contains("\"label\":\"绯红\"")
                .contains("\"total\":345")
                .contains("\"slug\":\"mono\"");

        HttpResponse<String> filtered = get("/api/v1/gallery?category=indigo&orientation=landscape&size=2");
        assertThat(filtered.statusCode()).isEqualTo(200);
        assertThat(filtered.body())
                .contains("\"total\":48")
                .contains("\"totalPages\":24")
                .contains("\"slug\":\"post-120570326\"")
                .contains("\"category\":{\"slug\":\"indigo\"")
                .contains("\"imageUrl\":\"/gallery/post-120570326.webp\"")
                .contains("\"thumbnailUrl\":\"/gallery/thumbs/post-120570326.webp\"");

        HttpResponse<String> featured = get("/api/v1/gallery?featured=true&size=3&sort=curated");
        assertThat(featured.statusCode()).isEqualTo(200);
        assertThat(featured.body())
                .contains("\"total\":3")
                .contains("\"slug\":\"post-119301060\"")
                .contains("\"featured\":true");

        HttpResponse<String> detail = get("/api/v1/gallery/post-119301060");
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(detail.body())
                .contains("\"title\":\"Summer Night\"")
                .contains("\"subtitle\":\"SHAFT · No. 119301060\"")
                .contains("\"orientation\":\"square\"")
                .contains("\"sourceFile\":\"Summer Night_119301060.png\"")
                .contains("\"fileFormat\":\"PNG\"")
                .contains("\"sourcePages\":1")
                .contains("\"width\":1024")
                .contains("\"height\":1024");

        HttpResponse<String> badCategory = get("/api/v1/gallery?category=attic");
        assertThat(badCategory.statusCode()).isEqualTo(400);
        assertThat(badCategory.body()).contains("\"code\":400").contains("不存在的展室");

        HttpResponse<String> badOrientation = get("/api/v1/gallery?orientation=panorama");
        assertThat(badOrientation.statusCode()).isEqualTo(400);
        assertThat(badOrientation.body()).contains("不支持的画幅筛选");

        HttpResponse<String> missing = get("/api/v1/gallery/missing-picture");
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(missing.body()).contains("\"code\":404").contains("没有找到这幅作品");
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
}
