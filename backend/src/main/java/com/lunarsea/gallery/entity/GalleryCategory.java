package com.lunarsea.gallery.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "gallery_categories")
public class GalleryCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 48)
    private String slug;

    @Column(name = "label", nullable = false, length = 48)
    private String label;

    @Column(name = "english_label", nullable = false, length = 64)
    private String englishLabel;

    @Column(name = "description", nullable = false, length = 240)
    private String description;

    @Column(name = "tone", nullable = false, length = 7)
    private String tone;

    @Column(name = "tint", nullable = false, length = 7)
    private String tint;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected GalleryCategory() {
        // Required by JPA.
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getLabel() {
        return label;
    }

    public String getEnglishLabel() {
        return englishLabel;
    }

    public String getDescription() {
        return description;
    }

    public String getTone() {
        return tone;
    }

    public String getTint() {
        return tint;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
