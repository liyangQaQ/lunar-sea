package com.lunarsea.gallery.service;

import com.lunarsea.common.api.PageResponse;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ResourceNotFoundException;
import com.lunarsea.common.storage.StorageUrlResolver;
import com.lunarsea.gallery.dto.GalleryCategoryRef;
import com.lunarsea.gallery.dto.GalleryCategoryResponse;
import com.lunarsea.gallery.dto.GalleryImageResponse;
import com.lunarsea.gallery.entity.GalleryCategory;
import com.lunarsea.gallery.entity.GalleryImage;
import com.lunarsea.gallery.repository.GalleryCategoryRepository;
import com.lunarsea.gallery.repository.GalleryImageRepository;
import com.lunarsea.gallery.repository.GallerySpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class GalleryService {

    private static final int MAX_PAGE_SIZE = 48;
    private static final Set<String> ORIENTATIONS = Set.of("landscape", "portrait", "square");

    private final GalleryImageRepository imageRepository;
    private final GalleryCategoryRepository categoryRepository;
    private final StorageUrlResolver storageUrlResolver;

    public GalleryService(
            GalleryImageRepository imageRepository,
            GalleryCategoryRepository categoryRepository,
            StorageUrlResolver storageUrlResolver
    ) {
        this.imageRepository = imageRepository;
        this.categoryRepository = categoryRepository;
        this.storageUrlResolver = storageUrlResolver;
    }

    public PageResponse<GalleryImageResponse> search(GalleryQuery query) {
        if (query.page() < 1) {
            throw new BadRequestException("page 必须大于等于 1");
        }
        if (query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new BadRequestException("size 必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }

        String category = normalize(query.category());
        if (category != null && !categoryRepository.existsBySlug(category)) {
            throw new BadRequestException("不存在的展室: " + query.category());
        }
        String orientation = normalize(query.orientation());
        if (orientation != null) {
            orientation = orientation.toLowerCase(Locale.ROOT);
            if (!ORIENTATIONS.contains(orientation)) {
                throw new BadRequestException("不支持的画幅筛选: " + query.orientation());
            }
        }
        String keyword = normalize(query.keyword());
        if (keyword != null && keyword.length() > 80) {
            throw new BadRequestException("搜索词不能超过 80 个字符");
        }

        Sort sort = resolveSort(query.sort());
        Specification<GalleryImage> specification =
                GallerySpecifications.matching(category, orientation, keyword, query.featured());
        Pageable pageable = PageRequest.of(query.page() - 1, query.size(), sort);
        Page<GalleryImage> result = imageRepository.findAll(specification, pageable);
        return PageResponse.of(result.map(this::toResponse));
    }

    public List<GalleryCategoryResponse> getCategories() {
        return categoryRepository.findAllByOrderBySortOrderAscIdAsc()
                .stream()
                .map(category -> new GalleryCategoryResponse(
                        category.getSlug(),
                        category.getLabel(),
                        category.getEnglishLabel(),
                        category.getDescription(),
                        category.getTone(),
                        category.getTint(),
                        imageRepository.countByCategoryIdAndDeletedAtIsNull(category.getId())
                ))
                .toList();
    }

    public GalleryImageResponse getBySlug(String slug) {
        if (!StringUtils.hasText(slug)) {
            throw new ResourceNotFoundException("没有找到这幅作品");
        }
        return imageRepository.findBySlugAndDeletedAtIsNull(slug.trim())
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("没有找到这幅作品"));
    }

    private GalleryImageResponse toResponse(GalleryImage image) {
        GalleryCategory category = image.getCategory();
        GalleryCategoryRef categoryRef = new GalleryCategoryRef(
                category.getSlug(),
                category.getLabel(),
                category.getEnglishLabel(),
                category.getTone(),
                category.getTint()
        );
        return new GalleryImageResponse(
                image.getId(),
                image.getSlug(),
                image.getTitle(),
                image.getSubtitle(),
                image.getDescription(),
                storageUrlResolver.resolvePublicUrl(image.getImageKey(), image.getImageUrl()),
                storageUrlResolver.resolvePublicUrl(image.getThumbnailKey(), image.getThumbnailUrl()),
                image.getSourceFile(),
                image.getSourceId(),
                image.getSourcePage(),
                image.getSourcePages(),
                image.getFileSize(),
                image.getFileFormat(),
                image.getWidth(),
                image.getHeight(),
                resolveOrientation(image.getWidth(), image.getHeight()),
                categoryRef,
                image.getAuthor(),
                image.getLocation(),
                image.getYear(),
                List.copyOf(image.getPalette()),
                List.copyOf(image.getTags()),
                image.isFeatured(),
                image.getCreatedAt()
        );
    }

    private String resolveOrientation(int width, int height) {
        if (width == height) {
            return "square";
        }
        return width > height ? "landscape" : "portrait";
    }

    private Sort resolveSort(String rawSort) {
        String sort = StringUtils.hasText(rawSort)
                ? rawSort.trim().toLowerCase(Locale.ROOT)
                : "curated";
        return switch (sort) {
            case "curated" -> Sort.by(Sort.Order.asc("sortOrder"), Sort.Order.asc("id"));
            case "latest" -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
            case "title" -> Sort.by(Sort.Order.asc("title"), Sort.Order.asc("id"));
            default -> throw new BadRequestException("不支持的排序方式: " + rawSort);
        };
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
