package com.lunarsea.gallery.repository;

import com.lunarsea.gallery.entity.GalleryImage;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class GallerySpecifications {

    private GallerySpecifications() {
    }

    public static Specification<GalleryImage> matching(
            String categorySlug,
            String orientation,
            String keyword,
            Boolean featured
    ) {
        return (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));

            if (StringUtils.hasText(categorySlug)) {
                Join<GalleryImage, com.lunarsea.gallery.entity.GalleryCategory> category = root.join("category", JoinType.INNER);
                predicates.add(builder.equal(category.get("slug"), categorySlug));
            }
            if (StringUtils.hasText(orientation)) {
                Expression<Integer> width = root.get("width");
                Expression<Integer> height = root.get("height");
                switch (orientation) {
                    case "landscape" -> predicates.add(builder.greaterThan(width, height));
                    case "portrait" -> predicates.add(builder.lessThan(width, height));
                    case "square" -> predicates.add(builder.equal(width, height));
                    default -> throw new IllegalArgumentException("Unsupported orientation: " + orientation);
                }
            }
            if (featured != null) {
                predicates.add(builder.equal(root.get("featured"), featured));
            }
            if (StringUtils.hasText(keyword)) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase(Locale.ROOT)) + "%";
                Expression<String> title = builder.lower(root.get("title"));
                Expression<String> subtitle = builder.lower(root.get("subtitle"));
                Expression<String> description = builder.lower(root.get("description"));
                Expression<String> sourceFile = builder.lower(root.get("sourceFile"));
                Expression<String> sourceId = builder.lower(root.get("sourceId"));
                Expression<String> author = builder.lower(root.get("author"));
                Expression<String> location = builder.lower(root.get("location"));
                predicates.add(builder.or(
                        builder.like(title, pattern, '\\'),
                        builder.like(subtitle, pattern, '\\'),
                        builder.like(description, pattern, '\\'),
                        builder.like(sourceFile, pattern, '\\'),
                        builder.like(sourceId, pattern, '\\'),
                        builder.like(author, pattern, '\\'),
                        builder.like(location, pattern, '\\')
                ));
            }

            if (predicates.isEmpty()) {
                return builder.conjunction();
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
