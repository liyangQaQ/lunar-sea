package com.lunarsea.gallery.repository;

import com.lunarsea.gallery.entity.GalleryImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface GalleryImageRepository extends JpaRepository<GalleryImage, Long>, JpaSpecificationExecutor<GalleryImage> {

    Optional<GalleryImage> findBySlug(String slug);

    Optional<GalleryImage> findBySlugAndDeletedAtIsNull(String slug);

    boolean existsBySlug(String slug);

    long countByCategoryIdAndDeletedAtIsNull(Long categoryId);

    @Query("select coalesce(min(image.sortOrder), 0) from GalleryImage image")
    int findMinSortOrder();
}
