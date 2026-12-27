package com.lunarsea.playback.repository;

import com.lunarsea.playback.entity.WatchProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WatchProgressRepository extends JpaRepository<WatchProgress, Long> {

    Optional<WatchProgress> findByUserIdAndEpisodeId(Long userId, Long episodeId);
}
