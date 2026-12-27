package com.lunarsea.reading.repository;

import com.lunarsea.reading.entity.ReadingProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReadingProgressRepository extends JpaRepository<ReadingProgress, Long> {

    List<ReadingProgress> findByUserIdOrderByUpdatedAtDesc(Long userId);

    Optional<ReadingProgress> findByUserIdAndBookId(Long userId, Long bookId);
}
