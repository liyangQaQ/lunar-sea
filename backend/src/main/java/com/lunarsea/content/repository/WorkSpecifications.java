package com.lunarsea.content.repository;

import com.lunarsea.content.entity.Genre;
import com.lunarsea.content.entity.Work;
import com.lunarsea.content.entity.WorkStatus;
import com.lunarsea.content.entity.WorkType;
import com.lunarsea.content.service.WorkQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class WorkSpecifications {

    private WorkSpecifications() {
    }

    public static Specification<Work> matching(
            WorkQuery query,
            WorkType type,
            WorkStatus status,
            WorkType excludedType
    ) {
        return (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (type != null) {
                predicates.add(builder.equal(root.get("type"), type));
            }
            if (excludedType != null) {
                predicates.add(builder.notEqual(root.get("type"), excludedType));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (query.year() != null) {
                predicates.add(builder.equal(root.get("releaseYear"), query.year()));
            }
            if (query.featured() != null) {
                predicates.add(builder.equal(root.get("featured"), query.featured()));
            }
            if (StringUtils.hasText(query.genre())) {
                Join<Work, Genre> genreJoin = root.join("genres", JoinType.INNER);
                predicates.add(builder.equal(genreJoin.get("slug"), query.genre().trim()));
                if (criteriaQuery != null) {
                    criteriaQuery.distinct(true);
                }
            }
            if (StringUtils.hasText(query.keyword())) {
                String pattern = "%" + escapeLike(query.keyword().trim().toLowerCase(Locale.ROOT)) + "%";
                Expression<String> title = builder.lower(root.get("title"));
                Expression<String> originalTitle = builder.lower(root.get("originalTitle"));
                Expression<String> creator = builder.lower(root.get("creator"));
                predicates.add(builder.or(
                        builder.like(title, pattern, '\\'),
                        builder.like(originalTitle, pattern, '\\'),
                        builder.like(creator, pattern, '\\')
                ));
            }

            if (predicates.isEmpty()) {
                return builder.conjunction();
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
