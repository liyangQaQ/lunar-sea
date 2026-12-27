package com.lunarsea.content.repository;

import com.lunarsea.content.entity.Genre;
import com.lunarsea.content.entity.Work;
import com.lunarsea.content.entity.WorkType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WorkRepository extends JpaRepository<Work, Long>, JpaSpecificationExecutor<Work> {

    Optional<Work> findBySlug(String slug);

    boolean existsBySlug(String slug);

    long countByType(WorkType type);

    List<Work> findByFeaturedTrueOrderByIdAsc(Pageable pageable);

    List<Work> findAllByOrderByRatingDescRatingCountDesc(Pageable pageable);

    List<Work> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    List<Work> findByTypeAndIdNotOrderByRatingDescRatingCountDesc(WorkType type, Long id, Pageable pageable);

    @Query("select distinct g from Work w join w.genres g order by g.name")
    List<Genre> findDistinctGenres();

    @Query("select distinct g from Work w join w.genres g where w.type = :type order by g.name")
    List<Genre> findDistinctGenresByType(@Param("type") WorkType type);
}
