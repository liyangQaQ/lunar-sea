package com.lunarsea.gallery.repository;

import com.lunarsea.gallery.entity.GalleryCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GalleryCategoryRepository extends JpaRepository<GalleryCategory, Long> {

    Optional<GalleryCategory> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<GalleryCategory> findAllByOrderBySortOrderAscIdAsc();
}
