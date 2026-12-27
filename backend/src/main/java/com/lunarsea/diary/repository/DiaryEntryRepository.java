package com.lunarsea.diary.repository;

import com.lunarsea.diary.entity.DiaryEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiaryEntryRepository extends JpaRepository<DiaryEntry, Long> {

    Page<DiaryEntry> findByUserId(Long userId, Pageable pageable);

    boolean existsByUserIdAndContentHash(Long userId, String contentHash);
}
