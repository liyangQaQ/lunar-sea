package com.lunarsea.content.service;

import com.lunarsea.common.api.PageResponse;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.common.storage.StorageUrlResolver;
import com.lunarsea.content.dto.CategoryResponse;
import com.lunarsea.content.dto.GenreResponse;
import com.lunarsea.content.dto.HomeResponse;
import com.lunarsea.content.dto.WorkCardResponse;
import com.lunarsea.content.dto.WorkDetailResponse;
import com.lunarsea.content.entity.Genre;
import com.lunarsea.content.entity.Work;
import com.lunarsea.content.entity.WorkStatus;
import com.lunarsea.content.entity.WorkType;
import com.lunarsea.content.repository.WorkRepository;
import com.lunarsea.content.repository.WorkSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ContentService {

    private static final int MAX_PAGE_SIZE = 48;
    private static final int MAX_HOME_LIMIT = 12;

    private final WorkRepository workRepository;
    private final StorageUrlResolver storageUrlResolver;

    public ContentService(WorkRepository workRepository, StorageUrlResolver storageUrlResolver) {
        this.workRepository = workRepository;
        this.storageUrlResolver = storageUrlResolver;
    }

    public HomeResponse getHome(int limit) {
        if (limit < 1 || limit > MAX_HOME_LIMIT) {
            throw new BadRequestException("limit 必须在 1 到 " + MAX_HOME_LIMIT + " 之间");
        }
        List<WorkCardResponse> featured = workRepository
                .findByFeaturedTrueOrderByIdAsc(PageRequest.of(0, limit))
                .stream()
                .map(this::toCard)
                .toList();
        List<WorkCardResponse> ranking = workRepository
                .findAllByOrderByRatingDescRatingCountDesc(PageRequest.of(0, 5))
                .stream()
                .map(this::toCard)
                .toList();
        List<WorkCardResponse> latest = workRepository
                .findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(0, Math.min(limit, 8)))
                .stream()
                .map(this::toCard)
                .toList();
        return new HomeResponse(featured, ranking, latest, getCategories());
    }

    public PageResponse<WorkCardResponse> search(WorkQuery query) {
        if (query.page() < 1) {
            throw new BadRequestException("page 必须大于等于 1");
        }
        if (query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new BadRequestException("size 必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }

        WorkType type = parseOptionalType(query.type());
        WorkType excludedType = parseOptionalType(query.excludeType());
        WorkStatus status = parseOptionalStatus(query.status());
        String genre = normalize(query.genre());
        String keyword = normalize(query.keyword());
        if (keyword != null && keyword.length() > 80) {
            throw new BadRequestException("搜索词不能超过 80 个字符");
        }
        if (query.year() != null && (query.year() < 1800 || query.year() > 2200)) {
            throw new BadRequestException("year 参数超出合理范围");
        }

        WorkQuery normalized = new WorkQuery(
                type == null ? null : type.slug(),
                genre == null ? null : genre.toLowerCase(Locale.ROOT),
                query.year(),
                keyword,
                status == null ? null : status.slug(),
                query.featured(),
                query.page(),
                query.size(),
                query.sort(),
                excludedType == null ? null : excludedType.slug()
        );

        Specification<Work> specification = WorkSpecifications.matching(normalized, type, status, excludedType);
        Pageable pageable = PageRequest.of(query.page() - 1, query.size(), resolveSort(query.sort()));
        Page<Work> result = workRepository.findAll(specification, pageable);
        return PageResponse.of(result.map(this::toCard));
    }

    public WorkDetailResponse getBySlug(String slug) {
        return toDetail(requireWork(slug));
    }

    public List<WorkCardResponse> getRelated(String slug, int limit) {
        if (limit < 1 || limit > 12) {
            throw new BadRequestException("limit 必须在 1 到 12 之间");
        }
        Work work = requireWork(slug);
        return workRepository
                .findByTypeAndIdNotOrderByRatingDescRatingCountDesc(
                        work.getType(),
                        work.getId(),
                        PageRequest.of(0, limit)
                )
                .stream()
                .map(this::toCard)
                .toList();
    }

    public List<CategoryResponse> getCategories() {
        return Arrays.stream(WorkType.values())
                .map(type -> new CategoryResponse(
                        type.slug(),
                        type.label(),
                        type.englishLabel(),
                        workRepository.countByType(type)
                ))
                .toList();
    }

    public List<GenreResponse> getGenres(String rawType) {
        List<Genre> genres;
        if (StringUtils.hasText(rawType)) {
            genres = workRepository.findDistinctGenresByType(requireType(rawType));
        } else {
            genres = workRepository.findDistinctGenres();
        }
        return genres.stream().map(this::toGenre).toList();
    }

    private Work requireWork(String slug) {
        if (!StringUtils.hasText(slug)) {
            throw new ResourceNotFoundException("没有找到这部作品");
        }
        return workRepository.findBySlug(slug.trim())
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这部作品"));
    }

    private WorkCardResponse toCard(Work work) {
        WorkType type = work.getType();
        WorkStatus status = work.getStatus();
        return new WorkCardResponse(
                work.getId(),
                work.getSlug(),
                type.slug(),
                type.label(),
                work.getTitle(),
                work.getOriginalTitle(),
                work.getTagline(),
                work.getSummary(),
                storageUrlResolver.resolvePublicUrl(work.getCoverKey(), work.getCoverUrl()),
                work.getReleaseYear(),
                status.slug(),
                status.labelFor(type),
                work.getRating(),
                work.getRatingCount(),
                work.getCreator(),
                work.getRegion(),
                toGenres(work),
                work.isFeatured(),
                work.getCreatedAt()
        );
    }

    private WorkDetailResponse toDetail(Work work) {
        WorkType type = work.getType();
        WorkStatus status = work.getStatus();
        Map<String, Object> metadata = work.getMetadata() == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(work.getMetadata()));
        return new WorkDetailResponse(
                work.getId(),
                work.getSlug(),
                type.slug(),
                type.label(),
                work.getTitle(),
                work.getOriginalTitle(),
                work.getTagline(),
                work.getSummary(),
                storageUrlResolver.resolvePublicUrl(work.getCoverKey(), work.getCoverUrl()),
                work.getReleaseYear(),
                status.slug(),
                status.labelFor(type),
                work.getRating(),
                work.getRatingCount(),
                work.getCreator(),
                work.getRegion(),
                toGenres(work),
                work.isFeatured(),
                metadata,
                work.getCreatedAt()
        );
    }

    private List<GenreResponse> toGenres(Work work) {
        return work.getGenres().stream()
                .sorted(Comparator.comparing(Genre::getId))
                .map(this::toGenre)
                .toList();
    }

    private GenreResponse toGenre(Genre genre) {
        return new GenreResponse(genre.getSlug(), genre.getName());
    }

    private Sort resolveSort(String rawSort) {
        String sort = StringUtils.hasText(rawSort) ? rawSort.trim().toLowerCase(Locale.ROOT) : "latest";
        return switch (sort) {
            case "latest" -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
            case "rating" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("ratingCount"));
            case "year" -> Sort.by(Sort.Order.desc("releaseYear"), Sort.Order.desc("id"));
            case "title" -> Sort.by(Sort.Order.asc("title"));
            default -> throw new BadRequestException("不支持的排序方式: " + rawSort);
        };
    }

    private WorkType parseOptionalType(String rawType) {
        if (!StringUtils.hasText(rawType)) {
            return null;
        }
        return requireType(rawType);
    }

    private WorkType requireType(String rawType) {
        return WorkType.fromSlug(rawType)
                .orElseThrow(() -> new BadRequestException("不支持的内容类型: " + rawType));
    }

    private WorkStatus parseOptionalStatus(String rawStatus) {
        if (!StringUtils.hasText(rawStatus)) {
            return null;
        }
        return WorkStatus.fromSlug(rawStatus)
                .orElseThrow(() -> new BadRequestException("不支持的内容状态: " + rawStatus));
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
